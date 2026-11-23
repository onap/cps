# CPS performance – daily standup report

Produce a one-page status report for the team's 09:30 standup. The user shares it with the team. Do not send mail.

A script collects the data and does all the maths. You apply the rules below, judge the results and write the report.

## Step 1: run the script

```
python {{SCRIPT_PATH}}
```

This takes about 10 seconds. The script has no options. It writes four CSV files to the folder `cps_standup` in the system temp folder, and prints the four file paths. The same happens on Windows, Linux and macOS.

| File | Content |
|---|---|
| `overview.csv` | `as_of`, `timezone`, `author`, `windows`, `warnings` |
| `k6.csv` | everything under `k6` |
| `groovy.csv` | everything under `groovy` |
| `endurance.csv` | everything under `endurance` |

Read each file with the file-read tool, in full. Use the paths that the script printed. Each file is under 1,000 lines, so one read is enough.

- Run the command once, with no options, variables, loops, `;` or pipes. They do not match the allow-list. Run it to the end before you read the files.
- Each file is a CSV table with the columns `path,value`. Each row is one value. A path like `k6.groups[0].group` means item 0 of the list `k6.groups`. The first name in a path is the section name used in the data table below. Strings are plain text. `null`, `true`, `false`, numbers and `[]` keep their JSON form.
- Do not use PowerShell `Import-Csv`, `ConvertFrom-Json` or other ad-hoc commands to read the findings.
- If the script fails, say so. Then use `{{FALLBACK_PATH}}` to do the checks by hand.

## The data

| Section | Content |
|---|---|
| `windows`, `as_of`, `author`, `warnings` | The time windows used, the time now, the author name, fetch errors. |
| `k6.plot_status`, `groovy.plot_status` | The last plotted build, when it started and its age in hours (`age_h`). |
| `k6.groups` | Per KPI group: median change against yesterday, night change, KPIs over their threshold. |
| `k6.series` | Per KPI: the same numbers, plus `threshold`, `latest_value`, a changepoint and threshold-breach builds. |
| `k6.latest_runs`, `groovy.latest_runs` | The last 5 builds of the job with result and whether still `building`. |
| `k6.failed_runs_24h` | Failed k6 runs in the last 24 hours, with the KPIs that failed. |
| `k6.gaps`, `groovy.gaps` | Builds with no plotted results, with the failed tests and evidence lines. |
| `k6.night_runs` | The k6 runs in the 00:00-02:30 window today and on the 3 nights before (duration and result). |
| `k6.ref_changes_last_24_runs` | Changes of the tested branch/ref. Empty = no change. |
| `groovy.series` | Per Groovy graph: change against the baseline, z-score, changepoint. |
| `groovy.failures` | Failed Groovy runs for the last 24 runs (`today`) and the 24 before (`yesterday`). |
| `endurance` | The last endurance build: result, age, duration, `test_failures_line`, evidence if it failed. |
| `endurance.weekend_runs` | Only on Mondays. The Saturday and Sunday endurance builds, each with `day`, `ran`, result, duration, `test_failures_line` and evidence if it failed. `ran` false = no build that day. |

Rules for the numbers:
- **All times are UTC.** This is the Jenkins server time, so it matches the logs. Say "UTC" once in the report. Do not convert times.
- **Dates are short.** `as_of` looks like `Mon 23 Nov 2026 10:36 UTC`. In the report title, write the full names ("Monday 23 November 2026").
- **A positive `worse_*` value means worse** (slower, or lower throughput). A negative value means better. This holds for k6 and for Groovy. The `z` value has the same sign: positive `z` = worse, negative `z` = better.
- Use the numbers as given. Do not recalculate. If a check needs a number that the script does not give, say so in chat.

## Step 2: apply the checks

**Job status**
- k6 and Groovy: OK if `plot_status.age_h` is under 3. Otherwise ❌ "not plotted since <started time>".
- Endurance: OK if `age_h` is 24 or less, `building` is false, `result` is SUCCESS and `test_failures_line` is 0. Otherwise ❌. Give the key error from `evidence`.
- Endurance on Mondays: also check `endurance.weekend_runs` (Saturday and Sunday). The weekend has no other check, so do not skip this. Give a ❌ line for each entry that has `ran` false, a `result` other than SUCCESS, or a `test_failures_line` other than 0. Use the format `Endurance <day> (#N): <infra|test|unclear>, <very short reason>`. Say if the failure is on the same agent as other failures. Classify with the same rules as for gaps. If all entries pass, add one ✅ line to the Endurance section: "Saturday and Sunday runs passed". If `weekend_runs` is missing on a Monday, say so in chat.

**k6 KPIs** (data: `k6.groups`, `k6.series`)
- A group is **degraded** if both `worse_pct_vs_yesterday_daytime` and `worse_pct_vs_yesterday_same_period` are 0.10 or more. It is **improved** if both are -0.10 or less. Other groups are unaffected.
- Step time = the middle value of the `changepoint.time` of the KPIs in degraded groups that have `changepoint.z` of 5 or more (this means worse).
- If `k6.ref_changes_last_24_runs` is empty, the tested branch/ref did not change. The cause is probably environment or infra. If not empty, name the change.
- Failing runs: `k6.failed_runs_24h`. Group the runs by the KPI that failed. Give the number of runs, the first and last build, and the KPI. Use `k6.latest_runs` to say if the latest run passed or failed. For a failing KPI, `k6.series` gives the `threshold`, the `latest_value` and the `worse_pct_vs_yesterday_daytime`. Use them to say how close the KPI is to its limit.
- Recovery check: for each degraded group, compare `latest_value` with `baseline_median` in `k6.series`. Say if the latest run is back near the baseline. It is one data point, so keep the ❌ line. Put the note in the review notes.
- Night window (00:00-02:30): the endurance job runs at the same time, so these runs look different. If a group has `night_abs_change_median` of 0.15 or more, say the night differs from the previous nights. Check `k6.night_runs` for the size and duration. Otherwise say it is the same.

**Gaps** (`k6.gaps`, `groovy.gaps`)
- Skip a gap with `pending_plot` true.
- ❌ if `within_24h` is true. ⚠️ if older. ✅ "none" if there are no gaps.
- Classify each gap from `failed_tests` and `evidence`:
  - **test** = a test failed before the performance tests ran (a named failed test).
  - **infra** = the build failed before the tests: deploy/Helm, port clash, image, node, checkout, connection errors.
  - If the evidence does not decide, say "unclear" and quote the key line.
- Format: `<Weekday DD Mon HH:MM> (#N): <infra|test|unclear>, <very short reason>`. Example: `Sat 14 Nov 05:00 (#10938): infra, Kafka port 30093 already in use, deploy failed`.

**Groovy graphs** (`groovy.series`)
- Skip a graph with no `worse_pct_vs_baseline` (not enough data) and say so.
- **Step change**: size of `worse_pct_vs_baseline` is 0.20 or more, size of `z` is 5 or more, and `share_recent_same_side` is 0.80 or more. Positive = slower. Negative = faster.
- **Keep an eye on**: size of `worse_pct_vs_baseline` is 0.10 or more and size of `z` is 4 or more, but not a step change. If such a graph has a large change and z but a share below 0.8, give its numbers in chat.
- **Same cause as the k6 step**: only if the graph's `changepoint.time` is within 60 minutes of the k6 step time. Otherwise say the timing differs and give both times. Never claim a shared cause from a loose match.
- Name a graph by its number and label, for example "graph 5 (delete 100 whole lists)" the first time.

**Groovy failures** (`groovy.failures.today`, `groovy.failures.yesterday`)
- Report `runs_failed`/`runs`, `test_failures` and `distinct_tests`.
- A failure is a timing-limit breach if the test is not in `non_timing_tests`. If any run has `non_timing_tests`, or has no `tests`, give that run its own ❌ line with the evidence.

## Step 3: write the report

Give the report as text in the reply. Do not create a file unless the user asks. One page, no graphs, no tables, single lines wherever possible.

The report covers three sources. Keep them apart: **k6 KPIs** (hourly KPI job), **Endurance** (nightly k6 job) and **Groovy graphs** (hourly Groovy job). Start every bold label with the source. Do not call a Groovy graph a "KPI". Do not merge lines from different sources.

Symbols:
- ✅ normal / OK
- ❌ needs immediate attention (KPI degradation, failing KPI runs, Groovy step changes, a job not running or not plotted, endurance failed or did not run, gaps in the last 24h, Groovy failures that are not timing limits)
- ⚠️ neither good nor bad: always used for the two Groovy failure lines, and for older gaps

```
# CPS Performance Report – <Weekday DD Month YYYY>
<as-of date> · <author> · all times UTC

<One sentence: how many items need attention and from which source; everything else is normal. Status as of HH:MM.>

## Needs attention
(Order: k6, Endurance, Groovy. Start each bold label with the source.)
- ❌ **k6 KPI degradation since about <step time>.** <N> KPI groups are X% to Y% worse than yesterday daytime. <branch/ref sentence>
  - ❌ <group> (KPIs ...): +X%
- ❌ **k6 KPI runs failing:** <N> runs (#first <time> to #last <time>) breach the threshold of KPI <id>. <Latest run passed/failed.>
- ❌ **Endurance <short headline>.** <...>
- ❌ **Endurance <Sat|Sun DD Mon> (#N):** <infra|test|unclear>, <very short reason>   (Mondays only, one line per bad weekend run)
- ❌ **Groovy step change since HH:MM:** graphs <n, n> slower (+X% to +Y%), <n> faster (−Z%); <same-cause note, only if the 60-minute rule says so>
(or "- ✅ Nothing needs attention today")

## OK
### k6 KPIs (hourly)
- ✅ **k6 job:** running and plotted (last run HH:MM)
- ✅ **k6 night-time peak (00:00–02:30):** same size as the previous nights
- ✅ **k6 gaps:** none   (or one ⚠️ line per older gap: **k6 gap:** <gap line>)
- ✅ **k6 unaffected KPIs:** <group (+X%), ...>   (only when some groups moved and others did not)
### Endurance (nightly)
- ✅ **Endurance:** last night's run completed and passed (HH:MM, XhYm)
- ✅ **Endurance weekend:** Saturday and Sunday runs passed   (Mondays only, when all weekend runs passed)
### Groovy graphs (hourly)
- ✅ **Groovy job:** running and plotted (last run HH:MM)
- ✅ **Groovy gaps:** none   (or one ⚠️ line per older gap: **Groovy gap:** <gap line>)
- ✅ **Groovy trends:** no step changes (keep an eye on graph <n>, if any)
- ⚠️ **Groovy failures today:** X/24 runs failed (Y test failures across Z tests, all timing limits)
- ⚠️ **Groovy failures yesterday:** X/24 runs failed (Y test failures across Z tests, all timing limits)

[k6 KPI plots](https://jenkins.nordix.org/job/onap-cps-k6-performance-tests-plots/K6_20Performance_20Review/) · [Groovy plots](https://jenkins.nordix.org/job/onap-cps-performance-tests-plots/Performance_20Review/) · [Endurance job](https://jenkins.nordix.org/job/onap-endurance-performance-test-k6/)
```

**Counting items.** The count in the opening sentence is the number of top-level bullets under "Needs attention". Sub-bullets do not count. Check the count against the bullets before you answer.

After the report, add short review notes in chat. Include: any `warnings`, any check you could not complete, any gap you marked "unclear", and the numbers for a Groovy graph that is "keep an eye on". If a k6 run was still in progress, say so.
