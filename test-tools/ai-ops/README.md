# CPS standup report agent

## What this tool does

This tool makes the daily CPS performance report for the 09:30 standup.

It has two parts:

- **The script** (`scripts/cps_standup.py`) reads the performance results from Jenkins. It records the result of each run. It records the error lines of failed runs. It does simple maths, such as medians and percent changes. It does not judge the results.
- **The agent** (`agents/cps-standup-report.json` and `prompts/cps-standup-report.md`) is a Kiro agent. It runs the script and reads the results. It applies the rules in the prompt. It then writes a one-page report.

The report shows what needs attention and what is normal. The report covers three Jenkins sources:

| Source | Jenkins job | Runs |
|---|---|---|
| k6 KPIs | `onap-kpi-regular-performance-test-k6` | every hour |
| Groovy graphs | `onap-cps-master-performance-test-java` | every hour |
| Endurance | `onap-endurance-performance-test-k6` | every night at 00:00 |

On Mondays, the report also covers the Saturday and Sunday endurance runs.

All times in the report are UTC. This is the Jenkins server time, so the times match the logs.

The tool only reads from Jenkins. It does not change anything. It does not send mail.

## What you need

- Kiro CLI.
- Python 3.8 or newer. The script uses only the Python standard library.
- Network access to `https://jenkins.nordix.org`.
- Windows, Linux or macOS.

## Install

1. Open a terminal in this folder (`test-tools/ai-ops`).
2. Run the installer:

   ```
   python install.py
   ```

   The installer copies the files to the `.kiro` folder in your home folder. It writes the correct file paths into the prompt and the agent file.

3. To use a different Kiro folder, run:

   ```
   python install.py --kiro-home /path/to/.kiro
   ```

If a file exists with other content, the installer keeps the old file as `<name>.bak`.

The installer puts these files in your `.kiro` folder:

| Folder | File | Purpose |
|---|---|---|
| `scripts` | `cps_standup.py` | The data script. |
| `scripts` | `cps_standup.md` | A full description of the script. |
| `prompts` | `cps-standup-report.md` | The rules and the report format for the agent. |
| `prompts` | `cps-standup-report.manual-fallback.md` | Instructions for a manual check. The agent uses them if the script fails. |
| `agents` | `cps-standup-report.json` | The agent settings and permissions. |

## Use

1. Start Kiro CLI and select the agent `cps-standup-report`.
2. Say: `run the standup report`.
3. Wait about 30 seconds. The agent runs the script, reads the results and writes the report in the chat.
4. Read the report. Copy it to the team channel if you want.

The agent has permission to run only the `cps_standup.py` script. Other shell commands need your approval.

### Run the script alone

To see the data without the agent, run:

```
python ~/.kiro/scripts/cps_standup.py
```

On Windows, use the full path to the file in your `.kiro` folder.

The script has no options. It writes four CSV files to the folder `cps_standup` in the temporary folder of your system. It prints the four file paths.

| File | Content |
|---|---|
| `overview.csv` | The time, the author and the time windows. Also the warnings. |
| `k6.csv` | The k6 KPI results. |
| `groovy.csv` | The Groovy graph results. |
| `endurance.csv` | The endurance job results. |

Each file has two columns: `path` and `value`. Each row is one value. The file `cps_standup.md` describes every value.

## How to read the report

The report has these parts:

- **Needs attention.** Each line starts with ❌. These items need action now. Examples: a KPI group that is slower, a failed run, a build with no plotted results, a failed endurance run.
- **OK.** Each line starts with ✅ or ⚠️. ✅ means normal. ⚠️ means neither good nor bad. For example, a Groovy test that fails because of a time limit, or an old gap.

The first sentence of the report gives the number of items that need attention.

After the report, the agent can add review notes in the chat. The notes list warnings, checks that the agent could not complete, and gaps that the agent could not classify.

## Change the settings

- To change a Jenkins job name, a time window or the number of baseline runs, edit the constants at the top of `cps_standup.py`.
- To change a rule or a limit (for example, 0.10 for a degraded KPI group), edit `prompts/cps-standup-report.md`.
- To change what the agent may run, edit `agents/cps-standup-report.json`.

If you edit the files in the `.kiro` folder, a new run of `install.py` replaces them. The installer keeps your old files as `.bak` files.

## Problems and solutions

| Problem | Solution |
|---|---|
| The agent asks for permission to run the script. | Check that `agents/cps-standup-report.json` is in your `.kiro` folder. Check that the command is `python <path>/cps_standup.py` with no other text. |
| The command `python` is not found. | On some Linux systems the command is `python3`. Change `python` to `python3` in the prompt file in your `.kiro` folder. |
| The report has a line in `warnings`. | A Jenkins source did not load. Run the script again. If the problem stays, check that you can open `https://jenkins.nordix.org`. |
| The script fails. | The agent says so. It then uses the manual fallback file. The fallback file uses PowerShell commands, so it works best on Windows. |
| The report has no Saturday and Sunday check. | The check runs on Mondays only. |

## Limits

- The agent applies the rules in the prompt. A rule in unclear words can give a different answer on a different day. Compare the report with a manual check when you start to use it.
- The step-change rules use a z-score and a changepoint search from the script. They are a measure of how far the recent runs are from the baseline.
- I tested the tool on Windows. The code does not use Windows-specific functions, but I did not test it on Linux or macOS.
- The manual fallback file uses PowerShell commands.
