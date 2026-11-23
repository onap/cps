# CPS performance – daily standup report

Produce a one-page, easy-to-read status report for the team's 09:30 standup. The user shares it with the team. Do not send mail.

All sources are public Nordix Jenkins pages (`https://jenkins.nordix.org`). Use the shell to fetch them (PowerShell `Invoke-RestMethod` / `Invoke-WebRequest`, or `curl`). Put downloaded files in a temp folder (`$env:TEMP\cps-standup`) and delete the folder at the end. Timestamps from the Jenkins API are UTC. This is the Jenkins server time, so it matches the logs. Report times in UTC (with weekday where a date is needed, e.g. "Sat 14 Nov 05:00").

Do the full analysis below, but the report itself shows only one line per check (see Report format). Keep the detail in your working, ready if the user asks a follow-up.

## Sources

| Set | Plot page | Test job (build times/results/logs) |
|---|---|---|
| KPI (k6) | `/job/onap-cps-k6-performance-tests-plots/K6_20Performance_20Review/` | `/job/onap-kpi-regular-performance-test-k6/` (hourly, on the hour) |
| Groovy | `/job/onap-cps-performance-tests-plots/Performance_20Review/` (Reference graphs) | `/job/onap-cps-master-performance-test-java/` (hourly, ~:31) |
| Endurance | – | `/job/onap-endurance-performance-test-k6/` (nightly 00:00, ~150 min) |

Raw plot data: each plot page has a **Zip** link (`<page>/*zip*/<name>.zip`) with the CSVs behind every graph. The `data/` folder itself is not browsable. Download the zip to the temp folder and expand it there.

Build list with times: `<job>/api/json?tree=builds[number,timestamp,duration,result,building]{0,120}`. Console log: `<job>/<n>/consoleText`. Do the work in as few large shell calls as possible (one for KPI + endurance, one for Groovy): the report is often needed minutes before standup.

## Checks

### 1. Job status
- KPI and Groovy: read the "Last updated for performance job build no. N on <date> at <time>" line (fetch `k6TestsPerformanceReview.html` / `GroovyPerformanceReference.html`). OK if that run started **less than 3 hours ago**; otherwise ❌ not plotted since …
- Endurance: latest build started within the last 24h, not still building, result SUCCESS and console ends with `TEST FAILURES: 0`. Note start time and duration. If failed, note the key error line.

### 2. KPI (k6) – last 24h vs previous day
- Zip: `K6_20Performance_20Review.zip`. Use `data/<id>_100.csv` (last 100 runs). Row format: `build,threshold,reference,value,,"branch/ref"`. `summary.csv` lists every KPI: `id,name,unit,threshold,reference,latest`. Throughput KPIs (handles/s, events/s, %) are higher-is-better; millisecond KPIs are lower-is-better.
- Map build → time with the test job API.
- **Night-time window (00:00–02:30):** the endurance job runs in parallel, so the runs in this window (usually 2) normally show a peak/trough and recover by the ~02:30 run. Do NOT leave these runs out: compare them per KPI with the same runs on the previous night(s): similar in size and duration, or larger/smaller/longer.
- Compare per KPI: yesterday daytime (08:00–23:59) vs runs since the window ended (≈02:30 → now), as % change per KPI group (3a–3e ID searches, 4a–4e searches, 13a–13e V2 searches, 5b/6b pass-through, 8/9 write data job, 10/11 ProvMnS, 1 registration, 2 de-registration, 0/7/12 HTTP failures/legacy batch/Kafka).
- Look for: degradation that persists after the window (compare with the night before); step changes; threshold breaches. Check the tested branch/ref column: if unchanged across a step, it points to an environment/infra change rather than code.
- Note which KPI breaches its threshold and whether runs are FAILURE because of it (console: `thresholds on metrics '<metric>' have been crossed`).

### 3. Gaps (KPI k6 AND Groovy)
- A gap = a build number of the test job that is missing from the plot data, i.e. a run that produced no results. Ignore the run still in progress.
  - KPI: compare build numbers in `data/<id>_100.csv` (last 100 runs, ~4 days) with the KPI test job's builds.
  - Groovy: compare build numbers in one `data/Reference/*.csv` file (e.g. `cps_writing_200_devices.csv`) over its last 100 builds with the Groovy test job's builds.
- For each gap open the console and find why it produced no results (usually near the end, or the first `<<< FAILURE!` / `<<< ERROR!` line). Classify: **infra** (failed before tests: deploy/Helm, port clash, image, node, checkout) or **test** (e.g. a unit/accuracy test failed before the performance tests ran).
- Report every gap, one line each: `<Weekday DD Mon HH:MM> (#N): <infra|test>, <very short reason>`. Examples:
  - `Sat 14 Nov 05:00 (#10938): infra, Kafka port 30093 already in use, deploy failed`
  - `Mon 16 Nov 00:42 (#22351): test, timer-accuracy check failed (2.06 s vs 2.04 s), so no performance results`
- Symbol: ❌ if the gap is in the last 24h, ⚠️ if older (still in the 100-run window), ✅ "none" if no gaps.

### 4. Groovy trends (step-change detection)
- Zip: `Performance_20Review.zip`, CSVs in `data/Reference/` (18 graphs). Row format: `build,value` (values hover around 100; higher = slower). Number the graphs in page order: 1 batch delete 100 whole lists, 2 create large schema set, 3 creating 33000 books, 4 delete 100 lists elements, 5 delete 100 whole lists, 6 query across anchors ancestors, 7 query across anchors leaf condition, 8 leaf condition and ancestors, 9 top element, 10 query for anchors 1 KB module, 11 query for anchors 1000 KB module, 12 read datatree all descendants, 13 replace 100 with 100 new nodes, 14 writing 200 devices, 15 writing 6400 books, 16 NCMP cpspath registry attributes query, 17 NCMP look up CM-handle by alternate-id, 18 NCMP update matching subscription.
- The signals are noisy, so look for a **step change** (a shift in level that persists), not a slow drift. Do not compare fixed 24h windows that straddle the change, and do not use the whole-week IQR as the noise level (spikes inflate it and hide a step).
- **Recent segment** = runs that started after the night-time window ended (≥ 02:30 today). **Baseline** = the 72 runs before 00:00 today (3 days).
- Per graph compute: baseline median `bm`; robust noise `s = 1.4826 × MAD(baseline)`; recent median `rm`; change `Δ% = rm / bm − 1`; robust z `= (rm − bm) / (1.2533 × s / √n)` (n = recent runs); and the share of recent runs on the same side of `bm` as `rm`.
- **Step change** if `|Δ%| ≥ 20%` AND `|z| ≥ 5` AND `≥ 80%` of recent runs on the same side. **Keep an eye on** if `|Δ%| ≥ 10%` and `|z| ≥ 4` but not a step change. Report the direction: slower (up) or faster (down).
- Cross-check with an automatic changepoint: for each split point in the last 24 runs (at least 6 runs after it), compute the same z against the 72 runs before the split and keep the split with the largest |z|. This finds steps that did not start at midnight. If several graphs step at about the same time as a KPI (k6) step, say they are probably the same cause.
- Validated on Wed 18 Nov: flags exactly graphs 5, 7, 10, 11, 17 slower (+36% to +60%) and 18 faster (−28%), all stepping at midnight like the k6 KPIs; 12 is "keep an eye on" (+16%).

### 5. Groovy failures
- Last 24 completed runs and the 24 before. For each FAILURE run, scan the console for `[ERROR] org.onap.cps....<X>PerfTest.<test> -- Time elapsed ... <<< FAILURE!` and confirm they are timing-limit breaches (`Condition not satisfied: recordedTimeInSec <= timeLimitFactor * expectedAverageTimeInSec`).
- Count runs failed / 24, test failures and distinct tests for each day. A failure that is NOT a timing-limit breach (error, infra, incomplete run) gets its own ❌ line.

## Report format

One page, no graphs, no tables, single lines wherever possible. Give the report as text in the reply, titled `CPS Performance Report – <Weekday DD Mon YYYY>`. Do not create a file unless the user asks. Symbols:
- ✅ normal / OK
- ❌ needs immediate attention (KPI degradation that persists, failing KPI runs, Groovy step changes, a job not running or not plotted, endurance failed or did not run, gaps in the last 24h, Groovy failures that are not timing limits)
- ⚠️ neither good nor bad: always used for the two Groovy failure lines, and for older gaps

Layout (bold label + short fact; a ❌ line moves up to "Needs attention"):

```
# CPS Performance Report – <Weekday DD Mon YYYY>
<as-of date> · <author>

<One sentence: how many items need attention and where from; everything else is normal. Status as of HH:MM.>

## Needs attention
- ❌ **<short headline>.** <one short sentence with the key number and likely cause>
- ❌ **Groovy step change since HH:MM:** graphs <n, n, n> slower (+X% to +Y%), <n> faster (−Z%); <same timing as the KPI drop, if so>
(or "- ✅ Nothing needs attention today")

## OK
- ✅ **KPI job:** running and plotted (last run HH:MM)
- ✅ **Groovy job:** running and plotted (last run HH:MM)
- ✅ **Endurance:** last night's run completed and passed (00:00, XhYm)
- ✅ **Night-time peak (00:00–02:30):** same size as the previous night
- ✅ **KPI gaps:** none   (or one ⚠️ line per older gap: **KPI gap:** <gap line>)
- ✅ **Groovy gaps:** none   (or one ⚠️ line per older gap: **Groovy gap:** <gap line>)
- ✅ **Unaffected KPIs:** <list>   (only when some KPIs moved and others did not)
- ✅ **Groovy trends:** no step changes (keep an eye on graph <n>, if any)
- ⚠️ **Groovy failures today:** X/24 runs failed (Y test failures across Z tests, all timing limits)
- ⚠️ **Groovy failures yesterday:** X/24 runs failed (Y test failures across Z tests, all timing limits)

[KPI plots](https://jenkins.nordix.org/job/onap-cps-k6-performance-tests-plots/K6_20Performance_20Review/) · [Groovy plots](https://jenkins.nordix.org/job/onap-cps-performance-tests-plots/Performance_20Review/) · [Endurance job](https://jenkins.nordix.org/job/onap-endurance-performance-test-k6/)
```

In chat, add one line only if the newest KPI run was still in progress or a check could not be completed.
