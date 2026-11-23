#!/usr/bin/env python3
"""CPS performance standup data collector.

The script fetches Nordix Jenkins data and does the maths. It makes no
judgement: the agent reads the numbers and applies the rules in its prompt.

All times are UTC. This is the Jenkins server time, so they match the logs.
In every number, a positive "worse" value means slower or lower throughput.

Usage (same on Windows, Linux and macOS):
    python cps_standup.py

The script takes no options. It writes four CSV files (columns: path, value) to the
folder cps_standup in the system temp folder, and prints the four file paths:
    overview.csv   time, author, time windows, warnings
    k6.csv         k6 KPIs
    groovy.csv     Groovy graphs
    endurance.csv  endurance job

Only the Python standard library is used.
"""
import csv
import getpass
import io
import json
import math
import os
import re
import statistics
import sys
import tempfile
import urllib.request
import zipfile
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone

JENKINS_BASE_URL = "https://jenkins.nordix.org/job/"
UTC = timezone.utc

BASELINE_RUN_COUNT = 72
NIGHT_END_TIME = (2, 30)
DAY_START_HOUR = 8
CHANGEPOINT_SEARCH_RUN_COUNT = 24
MIN_RUNS_AFTER_CHANGEPOINT = 6
MIN_RUNS_BEFORE_CHANGEPOINT = 20
CONSOLE_TAIL_BYTES = 400_000
OFFSET_PAST_END_OF_LOG = 10 ** 12
SECONDS_PER_DAY = 86400

K6_JOB = {"job_name": "onap-kpi-regular-performance-test-k6",
          "plot_path": "onap-cps-k6-performance-tests-plots/K6_20Performance_20Review/",
          "plot_page": "k6TestsPerformanceReview.html", "zip_name": "K6_20Performance_20Review",
          "reference_data_id": "0"}
GROOVY_JOB = {"job_name": "onap-cps-master-performance-test-java",
              "plot_path": "onap-cps-performance-tests-plots/Performance_20Review/",
              "plot_page": "GroovyPerformanceReference.html", "zip_name": "Performance_20Review",
              "reference_data_id": "14"}
ENDURANCE_JOB_NAME = "onap-endurance-performance-test-k6"

GROOVY_GRAPHS = [
    (1, "batch delete 100 whole lists", "cps_batch_delete_100_whole_lists"),
    (2, "create large schema set", "cps_create_large_schema_set"),
    (3, "creating 33000 books", "cps_creating_33000_books"),
    (4, "delete 100 lists elements", "cps_delete_100_lists_elements"),
    (5, "delete 100 whole lists", "cps_delete_100_whole_lists"),
    (6, "query across anchors ancestors", "cps_query_across_anchors_ancestors"),
    (7, "query across anchors leaf condition", "cps_query_across_anchors_leaf_condition"),
    (8, "leaf condition and ancestors", "cps_query_across_anchors_leaf_condition_and_ancestors"),
    (9, "top element", "cps_query_across_anchors_top_element"),
    (10, "query for anchors 1 KB module", "cps_query_for_anchors_with_1_kb_module"),
    (11, "query for anchors 1000 KB module", "cps_query_for_anchors_with_1000_kb_module"),
    (12, "read datatree all descendants", "cps_read_datatree_with_all_descendants"),
    (13, "replace 100 with 100 new nodes", "cps_replace_100_with_100_new_nodes"),
    (14, "writing 200 devices", "cps_writing_200_devices"),
    (15, "writing 6400 books", "cps_writing_6400_books"),
    (16, "NCMP cpspath registry attributes query", "ncmp_cpspath_registry_attributes_query"),
    (17, "NCMP look up CM-handle by alternate-id", "ncmp_look_up_cm-handle_by_alternate-id"),
    (18, "NCMP update matching subscription", "ncmp_update_matching_subscription"),
]
KPI_GROUPS = [
    ("3a-3e ID searches", {"3"}), ("4a-4e searches", {"4"}), ("13a-13e V2 searches", {"13"}),
    ("5b/6b pass-through", {"5", "6"}), ("8/9 write data job", {"8", "9"}), ("10/11 ProvMnS", {"10", "11"}),
    ("1 registration", {"1"}), ("2 de-registration", {"2"}),
    ("0/7/12 failures/legacy batch/Kafka", {"0", "7", "12"}),
]

DAY_NAMES = "Mon Tue Wed Thu Fri Sat Sun".split()
MONTH_NAMES = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split()
OUTPUT_FOLDER = os.path.join(tempfile.gettempdir(), "cps_standup")
SOURCE_NAMES = ("k6", "groovy", "endurance")


def datetime_from_millis(milliseconds):
    return datetime.fromtimestamp(milliseconds / 1000, UTC)


def utc_datetime(day, hour=0, minute=0):
    return datetime(day.year, day.month, day.day, hour, minute, tzinfo=UTC)


def format_day(moment):
    return f"{DAY_NAMES[moment.weekday()]} {moment.day:02d} {MONTH_NAMES[moment.month - 1]}"


def format_time(moment):
    return f"{format_day(moment)} {moment:%H:%M}"


class TimeWindows:
    def __init__(self, now):
        self.now = now
        today = now.date()
        yesterday = today - timedelta(days=1)
        self.today_midnight = utc_datetime(today)
        self.recent_start = utc_datetime(today, *NIGHT_END_TIME)
        self.yesterday_daytime = (utc_datetime(yesterday, DAY_START_HOUR), self.today_midnight)
        time_since_recent_start = max(now - self.recent_start, timedelta(0))
        yesterday_recent_start = utc_datetime(yesterday, *NIGHT_END_TIME)
        self.yesterday_same_period = (yesterday_recent_start, yesterday_recent_start + time_since_recent_start)
        self.nights = []
        for days_back in range(4):
            night_day = today - timedelta(days=days_back)
            self.nights.append((utc_datetime(night_day), utc_datetime(night_day, *NIGHT_END_TIME)))

    def describe(self):
        def span(window):
            return f"{format_time(window[0])} - {format_time(window[1])}"
        return {"recent_runs": f"{format_time(self.recent_start)} - now",
                "baseline": f"last {BASELINE_RUN_COUNT} runs before {format_time(self.today_midnight)}",
                "yesterday_daytime": span(self.yesterday_daytime),
                "yesterday_same_period": span(self.yesterday_same_period),
                "night_today": span(self.nights[0])}


def fetch(url, attempts=3):
    last_error = None
    for _ in range(attempts):
        try:
            with urllib.request.urlopen(url, timeout=90) as response:
                return response.read(), dict(response.headers)
        except Exception as error:
            last_error = error
    raise RuntimeError(f"fetch failed: {url}: {last_error}")


def fetch_text(path):
    return fetch(JENKINS_BASE_URL + path)[0].decode("utf-8", "replace")


def fetch_builds_by_number(job_name, limit=160):
    fields = f"allBuilds[number,timestamp,duration,result,building]{{0,{limit}}}"
    builds = json.loads(fetch_text(f"{job_name}/api/json?tree={fields}"))["allBuilds"]
    return {build["number"]: build for build in builds}


def fetch_zip(path):
    return zipfile.ZipFile(io.BytesIO(fetch(JENKINS_BASE_URL + path)[0]))


def fetch_console_tail(job_name, build_number, size=CONSOLE_TAIL_BYTES):
    url = f"{JENKINS_BASE_URL}{job_name}/{build_number}/logText/progressiveText?start="
    total_size = int(fetch(url + str(OFFSET_PAST_END_OF_LOG))[1].get("X-Text-Size", 0))
    body = fetch(url + str(max(0, total_size - size)))[0]
    return total_size, body.decode("utf-8", "replace").replace("\r", "")


def median(values):
    return statistics.median(values) if values else None


def round_significant(number, digits=4):
    return None if number is None else float(f"{number:.{digits}g}")


def percent_change(new_values, old_values):
    new_median, old_median = median(new_values), median(old_values)
    if new_median is None or not old_median:
        return None
    return new_median / old_median - 1


def compare_to_baseline(baseline_values, recent_values):
    baseline_median = median(baseline_values)
    absolute_deviations = [abs(value - baseline_median) for value in baseline_values]
    noise = max(1.4826 * median(absolute_deviations), abs(baseline_median) * 0.005, 1e-12)
    recent_median = median(recent_values)
    recent_count = len(recent_values)
    direction = 1 if recent_median >= baseline_median else -1
    same_side_count = sum(1 for value in recent_values if (value - baseline_median) * direction > 0)
    return {"baseline_median": baseline_median, "recent_median": recent_median,
            "percent_change": (recent_median / baseline_median - 1) if baseline_median else None,
            "z_score": (recent_median - baseline_median) / (1.2533 * noise / math.sqrt(recent_count)),
            "share_same_side": same_side_count / recent_count}


def find_changepoint(values):
    best = None
    first_split = max(0, len(values) - CHANGEPOINT_SEARCH_RUN_COUNT)
    last_split = len(values) - MIN_RUNS_AFTER_CHANGEPOINT
    for split in range(first_split, last_split + 1):
        baseline_values = values[max(0, split - BASELINE_RUN_COUNT):split]
        if len(baseline_values) < MIN_RUNS_BEFORE_CHANGEPOINT:
            continue
        candidate = dict(compare_to_baseline(baseline_values, values[split:]), split_index=split)
        if best is None or abs(candidate["z_score"]) > abs(best["z_score"]):
            best = candidate
    return best


def read_k6_kpi_data(plot_zip):
    folder = plot_zip.namelist()[0].split("/")[0]
    file_names = set(plot_zip.namelist())
    all_data = []
    summary_text = plot_zip.read(f"{folder}/summary.csv").decode("utf-8")
    for summary_row in csv.reader(io.StringIO(summary_text)):
        if len(summary_row) < 6 or not summary_row[0].strip():
            continue
        kpi_id, label, unit = summary_row[0].strip(), summary_row[1], summary_row[2]
        data_file = f"{folder}/data/{kpi_id}_100.csv"
        if data_file not in file_names:
            continue
        points = []
        for row in csv.reader(io.StringIO(plot_zip.read(data_file).decode("utf-8"))):
            if len(row) >= 4 and row[0].strip().isdigit():
                try:
                    points.append({"build": int(row[0]), "value": float(row[3]), "threshold": float(row[1]),
                                   "ref": row[5] if len(row) > 5 else ""})
                except ValueError:
                    pass
        lower_is_better = "millisecond" in unit.lower() or "failed" in unit.lower()
        all_data.append({"id": kpi_id, "label": label, "unit": unit,
                          "lower_is_better": lower_is_better, "points": points})
    return all_data


def read_groovy_graph_data(plot_zip):
    folder = plot_zip.namelist()[0].split("/")[0]
    all_data = []
    for number, label, csv_name in GROOVY_GRAPHS:
        data_file = f"{folder}/data/Reference/{csv_name}.csv"
        points = []
        if data_file in plot_zip.namelist():
            for row in csv.reader(io.StringIO(plot_zip.read(data_file).decode("utf-8"))):
                if len(row) >= 2 and row[0].strip().isdigit():
                    try:
                        points.append({"build": int(row[0]), "value": float(row[1])})
                    except ValueError:
                        pass
        all_data.append({"id": str(number), "label": label, "unit": "relative time (about 100)",
                          "lower_is_better": True, "points": points})
    return all_data


def summarise_data(data, builds_by_number, windows):
    direction = 1 if data["lower_is_better"] else -1

    def as_worse(change):
        return None if change is None else direction * change

    timed_points = [(point, datetime_from_millis(builds_by_number[point["build"]]["timestamp"]))
                    for point in data["points"] if point["build"] in builds_by_number]

    def values_between(start, end):
        return [point["value"] for point, started in timed_points if start <= started < end]

    recent_values = values_between(windows.recent_start, windows.now + timedelta(days=1))
    baseline_values = [point["value"] for point, started in timed_points
                       if started < windows.today_midnight][-BASELINE_RUN_COUNT:]
    summary = {"id": data["id"], "label": data["label"], "unit": data["unit"],
               "lower_is_better": data["lower_is_better"],
               "n_recent": len(recent_values), "n_baseline": len(baseline_values)}
    if len(baseline_values) >= MIN_RUNS_BEFORE_CHANGEPOINT and len(recent_values) >= MIN_RUNS_AFTER_CHANGEPOINT:
        baseline = compare_to_baseline(baseline_values, recent_values)
        summary.update(baseline_median=round_significant(baseline["baseline_median"]),
                       recent_median=round_significant(baseline["recent_median"]),
                       worse_pct_vs_baseline=round_significant(as_worse(baseline["percent_change"])),
                       z=round_significant(direction * baseline["z_score"], 3),
                       share_recent_same_side=round_significant(baseline["share_same_side"], 2))
    yesterday_daytime_values = values_between(*windows.yesterday_daytime)
    yesterday_same_period_values = values_between(*windows.yesterday_same_period)
    summary["n_yesterday_daytime"] = len(yesterday_daytime_values)
    summary["worse_pct_vs_yesterday_daytime"] = round_significant(
        as_worse(percent_change(recent_values, yesterday_daytime_values)))
    summary["worse_pct_vs_yesterday_same_period"] = round_significant(
        as_worse(percent_change(recent_values, yesterday_same_period_values)))
    tonight_values = values_between(*windows.nights[0])
    summary["night_worse_pct_vs_previous_nights"] = [
        round_significant(as_worse(percent_change(tonight_values, values_between(*earlier_night))))
        for earlier_night in windows.nights[1:]]
    all_values = [point["value"] for point, _ in timed_points]
    enough_runs = len(all_values) >= MIN_RUNS_BEFORE_CHANGEPOINT + MIN_RUNS_AFTER_CHANGEPOINT
    changepoint = find_changepoint(all_values) if enough_runs else None
    if changepoint:
        point, started = timed_points[changepoint["split_index"]]
        summary["changepoint"] = {"build": point["build"], "time": format_time(started),
                                  "worse_pct": round_significant(as_worse(changepoint["percent_change"])),
                                  "z": round_significant(direction * changepoint["z_score"], 3),
                                  "runs_after": len(all_values) - changepoint["split_index"]}
    if data["points"] and "threshold" in data["points"][0]:
        latest = data["points"][-1]
        summary["threshold"] = latest["threshold"]
        summary["latest_value"] = round_significant(latest["value"])
        summary["threshold_breach_builds_since_recent"] = [
            point["build"] for point, started in timed_points
            if started >= windows.recent_start and
            (point["value"] > point["threshold"] if data["lower_is_better"] else point["value"] < point["threshold"])]
    return summary


def parse_failed_tests(console_text):
    entries, inside_results, section, current = [], False, None, None
    for line in console_text.split("\n"):
        if re.match(r"^(\[\w+\]\s+)?Results:\s*$", line):
            inside_results, section, current = True, None, None
        elif not inside_results:
            continue
        elif re.match(r"^\[(ERROR|INFO|WARNING)\] Tests run:", line):
            inside_results, current = False, None
        elif line.startswith("[ERROR] Failures:"):
            section, current = "failure", None
        elif line.startswith("[ERROR] Errors:"):
            section, current = "error", None
        elif re.match(r"^\[(ERROR|WARNING)\]   \S", line) and section:
            body = re.sub(r"^\[\w+\]\s+", "", line)
            name = re.split(r":\d+|\s»", body)[0].strip().rstrip(".")
            current = {"section": section, "name": name, "body": body}
            entries.append(current)
        elif line.startswith("[INFO]"):
            current = None
        elif current is not None:
            current["body"] += "\n" + line
    return [{"name": entry["name"], "section": entry["section"],
             "timing_limit": entry["section"] == "failure" and "timeLimitFactor" in entry["body"]}
            for entry in entries]


def extract_error_lines(console_text, limit=5):
    application_log_line = re.compile(r"^\d{4}-\d\d-\d\dT")
    error_line = re.compile(r"<<< (FAILURE|ERROR)!|\bERROR\b|FAILED|\bfailed\b|already in use|Error:")
    lines = [line.strip() for line in console_text.split("\n") if line.strip()]
    decisive_lines = [line for line in lines if re.search(r"<<< (FAILURE|ERROR)!|Failed to execute goal", line)]
    build_tool_lines = [line for line in lines if error_line.search(line)
                        and not application_log_line.match(line) and "BUILD FAILURE" not in line]
    chosen = (decisive_lines[:3] or build_tool_lines[:3]) + build_tool_lines[-2:] \
        or [line for line in lines if error_line.search(line)][-3:]
    return list(dict.fromkeys(line[:220] for line in chosen))[:limit]


def read_console_facts(job_name, build_number):
    try:
        log_size, console_text = fetch_console_tail(job_name, build_number)
    except Exception as error:
        return {"build": build_number, "error": str(error)}
    failures_match = re.search(r"TEST FAILURES: (\d+)", console_text)
    return {"build": build_number, "log_bytes": log_size, "failed_tests": parse_failed_tests(console_text),
            "failed_kpis": sorted(set(re.findall(r"^(\d+[a-e]?)\s{2,}.*\s❌\s*$", console_text, re.M))),
            "thresholds_crossed": sorted(set(re.findall(r"thresholds on metrics '([^']+)' have been crossed", console_text))),
            "test_failures_line": int(failures_match.group(1)) if failures_match else None,
            "evidence": extract_error_lines(console_text)}


def read_console_facts_for_builds(job_name, build_numbers):
    unique_numbers = sorted(set(build_numbers))
    with ThreadPoolExecutor(max_workers=6) as executor:
        facts = executor.map(lambda number: read_console_facts(job_name, number), unique_numbers)
        return dict(zip(unique_numbers, facts))


def describe_build(build, windows):
    started = datetime_from_millis(build["timestamp"])
    age_hours = (windows.now - started).total_seconds() / 3600
    return {"build": build["number"], "time": format_time(started), "age_h": round_significant(age_hours, 3),
            "result": build["result"], "duration_min": round(build["duration"] / 60000)}


def find_unplotted_builds(job, builds_by_number, plotted_build_numbers, last_plotted_build, windows):
    if not plotted_build_numbers:
        return []
    unplotted = []
    for number, build in sorted(builds_by_number.items()):
        if number < min(plotted_build_numbers) or number in plotted_build_numbers:
            continue
        if build["building"] or build["result"] is None:
            continue
        if build["result"] == "SUCCESS" and last_plotted_build and number > last_plotted_build:
            continue
        unplotted.append(describe_build(build, windows))
    console_facts = read_console_facts_for_builds(job["job_name"], [gap["build"] for gap in unplotted])
    for gap in unplotted:
        gap["within_24h"] = gap["age_h"] <= 24
        gap["pending_plot"] = bool(last_plotted_build and gap["build"] > last_plotted_build and gap["age_h"] < 2)
        facts = console_facts[gap["build"]]
        gap.update({key: value for key, value in facts.items() if key in ("failed_tests", "evidence", "error")})
    return unplotted


def collect_plotted_job(job, windows, read_data):
    builds_by_number = fetch_builds_by_number(job["job_name"])
    all_data = read_data(fetch_zip(job["plot_path"] + f"*zip*/{job['zip_name']}.zip"))
    reference_data = next((h for h in all_data if h["id"] == job["reference_data_id"]), all_data[0])
    plotted_build_numbers = {point["build"] for point in reference_data["points"]}
    plot_page = fetch_text(job["plot_path"] + job["plot_page"])
    last_plotted_match = re.search(r"Last updated for performance job build no\. (\d+) on ([^<]+)", plot_page)
    last_plotted_build = int(last_plotted_match.group(1)) if last_plotted_match else None
    plot_status = {"last_plotted_build": last_plotted_build,
                   "page_text": last_plotted_match.group(0) if last_plotted_match else None}
    if last_plotted_build in builds_by_number:
        plot_status.update(describe_build(builds_by_number[last_plotted_build], windows))
    newest_builds = sorted(builds_by_number.values(), key=lambda build: -build["number"])[:5]
    findings = {"plot_status": plot_status,
                "series": [summarise_data(data, builds_by_number, windows) for data in all_data],
                "latest_runs": [dict(describe_build(build, windows), building=build["building"]) for build in newest_builds],
                "gaps": find_unplotted_builds(job, builds_by_number, plotted_build_numbers, last_plotted_build, windows)}
    return findings, builds_by_number, all_data


def summarise_kpi_group(label, kpi_numbers, kpi_summaries):
    members = [summary for summary in kpi_summaries if re.match(r"\d+", summary["id"]).group(0) in kpi_numbers]
    if not members:
        return None

    def values_of(key):
        return [member[key] for member in members if member.get(key) is not None]

    night_changes = [abs(change) for member in members
                     for change in member["night_worse_pct_vs_previous_nights"] if change is not None]
    return {"group": label, "kpis": [member["id"] for member in members],
            "worse_pct_vs_yesterday_daytime": round_significant(median(values_of("worse_pct_vs_yesterday_daytime"))),
            "worse_pct_vs_yesterday_same_period": round_significant(median(values_of("worse_pct_vs_yesterday_same_period"))),
            "night_abs_change_median": round_significant(median(night_changes)),
            "kpis_breaching_threshold": [member["id"] for member in members
                                         if member.get("threshold_breach_builds_since_recent")]}


def collect_k6(windows):
    findings, builds_by_number, all_data = collect_plotted_job(K6_JOB, windows, read_k6_kpi_data)
    group_summaries = [summarise_kpi_group(label, numbers, findings["series"]) for label, numbers in KPI_GROUPS]
    findings["groups"] = [group for group in group_summaries if group]
    findings["night_runs"] = [
        dict(describe_build(build, windows), night=f"-{days_back}d" if days_back else "today")
        for days_back, (night_start, night_end) in enumerate(windows.nights)
        for build in builds_by_number.values()
        if night_start <= datetime_from_millis(build["timestamp"]) < night_end]
    reference_data = next(h for h in all_data if h["id"] == K6_JOB["reference_data_id"])
    recent_points = reference_data["points"][-CHANGEPOINT_SEARCH_RUN_COUNT:]
    findings["ref_changes_last_24_runs"] = [
        {"build": current["build"], "time": format_time(datetime_from_millis(builds_by_number[current["build"]]["timestamp"])),
         "from": previous["ref"], "to": current["ref"]}
        for previous, current in zip(recent_points, recent_points[1:])
        if previous["ref"] != current["ref"] and current["build"] in builds_by_number]
    failed_builds = [build for build in builds_by_number.values()
                     if build["result"] not in (None, "SUCCESS")
                     and (windows.now - datetime_from_millis(build["timestamp"])).total_seconds() <= SECONDS_PER_DAY]
    console_facts = read_console_facts_for_builds(K6_JOB["job_name"], [build["number"] for build in failed_builds])
    findings["failed_runs_24h"] = []
    for build in sorted(failed_builds, key=lambda build: build["number"]):
        facts = console_facts[build["number"]]
        failed_run = dict(describe_build(build, windows), failed_kpis=facts.get("failed_kpis"),
                          thresholds_crossed=facts.get("thresholds_crossed"))
        if not facts.get("failed_kpis"):
            failed_run["evidence"] = facts.get("evidence", [])
        findings["failed_runs_24h"].append(failed_run)
    return findings


def summarise_groovy_failures(recent_builds, console_facts, windows):
    failed_builds = [build for build in recent_builds if build["result"] != "SUCCESS"]
    failed_tests = [test for build in failed_builds for test in console_facts[build["number"]].get("failed_tests", [])]
    failed_runs = []
    for build in failed_builds:
        facts = console_facts[build["number"]]
        test_names = [test["name"] for test in facts.get("failed_tests", [])]
        non_timing_tests = [test["name"] for test in facts.get("failed_tests", []) if not test["timing_limit"]]
        failed_run = dict(describe_build(build, windows), tests=test_names, non_timing_tests=non_timing_tests)
        if non_timing_tests or not test_names:
            failed_run["evidence"] = facts.get("evidence", [])
        failed_runs.append(failed_run)
    return {"runs": len(recent_builds), "runs_failed": len(failed_builds), "test_failures": len(failed_tests),
            "distinct_tests": len({test["name"] for test in failed_tests}),
            "range": f"#{recent_builds[-1]['number']} - #{recent_builds[0]['number']}",
            "failed_runs": failed_runs}


def collect_groovy(windows):
    findings, builds_by_number, _ = collect_plotted_job(GROOVY_JOB, windows, read_groovy_graph_data)
    finished_builds = sorted((build for build in builds_by_number.values()
                              if build["result"] is not None and not build["building"]),
                             key=lambda build: -build["number"])
    builds_by_period = {"today": finished_builds[:24], "yesterday": finished_builds[24:48]}
    failed_numbers = [build["number"] for builds in builds_by_period.values()
                      for build in builds if build["result"] != "SUCCESS"]
    console_facts = read_console_facts_for_builds(GROOVY_JOB["job_name"], failed_numbers)
    findings["failures"] = {period: summarise_groovy_failures(builds, console_facts, windows)
                            for period, builds in builds_by_period.items()}
    return findings


def describe_endurance_build(build, windows):
    description = dict(describe_build(build, windows), building=build["building"])
    facts = read_console_facts(ENDURANCE_JOB_NAME, build["number"])
    description["test_failures_line"] = facts.get("test_failures_line")
    if build["result"] != "SUCCESS" or facts.get("test_failures_line") != 0:
        description["evidence"] = facts.get("evidence", [])
    return description


def collect_endurance(windows):
    newest_first = sorted(fetch_builds_by_number(ENDURANCE_JOB_NAME, 30).values(), key=lambda build: -build["number"])
    latest_build = newest_first[0]
    findings = describe_endurance_build(latest_build, windows)
    findings["recent_results"] = [build["result"] for build in newest_first[:7]]
    is_monday = windows.now.weekday() == 0
    if is_monday:
        findings["weekend_runs"] = []
        saturday_and_sunday = [windows.now.date() - timedelta(days=days_back) for days_back in (2, 1)]
        for day in saturday_and_sunday:
            day_start, day_end = utc_datetime(day), utc_datetime(day + timedelta(days=1))
            builds_on_day = [build for build in newest_first
                             if day_start <= datetime_from_millis(build["timestamp"]) < day_end]
            if not builds_on_day:
                findings["weekend_runs"].append({"day": format_day(day), "ran": False})
            findings["weekend_runs"] += [dict(describe_endurance_build(build, windows), day=format_day(day), ran=True)
                                         for build in builds_on_day if build is not latest_build]
    return findings


def default_author():
    configured_name = os.environ.get("CPS_REPORT_AUTHOR")
    if configured_name:
        return configured_name
    try:
        login = getpass.getuser()
    except Exception:
        return "unknown"
    spaced_login = re.sub(r"(?<=[a-z])(?=[A-Z])", " ", login)
    return re.sub(r"[._-]+", " ", spaced_login).title() if spaced_login.islower() else spaced_login


def flatten_to_paths(node, path=""):
    if isinstance(node, dict) and node:
        for key, child in node.items():
            yield from flatten_to_paths(child, f"{path}.{key}" if path else key)
    elif isinstance(node, list) and node:
        for index, child in enumerate(node):
            yield from flatten_to_paths(child, f"{path}[{index}]")
    else:
        yield path, node


def write_findings_file(file_name, findings, path_prefix=""):
    rows = [[path, value if isinstance(value, str) else json.dumps(value)]
            for path, value in flatten_to_paths(findings, path_prefix)]
    file_path = os.path.join(OUTPUT_FOLDER, file_name)
    with open(file_path, "w", encoding="utf-8", newline="") as output_file:
        writer = csv.writer(output_file, lineterminator="\n")
        writer.writerow(["path", "value"])
        writer.writerows(rows)
    return file_path


def collect_all_findings():
    windows = TimeWindows(datetime.now(UTC))
    findings = {"as_of": f"{format_day(windows.now)} {windows.now.year} {windows.now:%H:%M} UTC",
                "timezone": "UTC (Jenkins server time)", "author": default_author(),
                "windows": windows.describe(), "warnings": []}
    collectors = {"k6": collect_k6, "groovy": collect_groovy, "endurance": collect_endurance}
    with ThreadPoolExecutor(max_workers=len(collectors)) as executor:
        pending = {source: executor.submit(collect, windows) for source, collect in collectors.items()}
        for source, future in pending.items():
            try:
                findings[source] = future.result()
            except Exception as error:
                findings[source] = {"error": str(error)}
                findings["warnings"].append(f"{source}: {error}")
    return findings


def main():
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    findings = collect_all_findings()
    os.makedirs(OUTPUT_FOLDER, exist_ok=True)
    overview = {name: value for name, value in findings.items() if name not in SOURCE_NAMES}
    file_paths = [write_findings_file("overview.csv", overview)]
    file_paths += [write_findings_file(f"{source}.csv", findings[source], source) for source in SOURCE_NAMES]
    print("\n".join(file_paths))


if __name__ == "__main__":
    main()
