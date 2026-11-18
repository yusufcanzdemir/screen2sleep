# Screen2Sleep AI — Project Context for AI Assistants

Oct 23, 2026 · @Yusuf

## How to use this document

Paste or attach this whole document at the start of a new AI chat, then add your own task underneath. It tells the assistant what Screen2Sleep AI is, what has already been decided, and which rules it must never break.

Every decision below carries one of three labels:

| Label | Meaning for the assistant |
| --- | --- |
| **DECIDED** | Agreed by the team and written in the submitted concept note. Follow it; do not propose alternatives unless asked. |
| **DEFAULT** | Current best choice. Use it, but say so if the task reveals a problem with it. |
| **OPEN** | Not decided yet. Ask the user, or propose one option and mark it clearly as a proposal. |

Instructions for the assistant:

- If something is not covered here, ask the user instead of guessing. Do not invent dataset columns, file paths or API behaviour.
- When code depends on an **OPEN** item, isolate it behind a constant, config value or interface so it can change later.
- Keep Python and Kotlin behaviour identical for anything that crosses the parameter contract (see Parameter contract).
- Write code, comments, identifiers and commit messages in English. The team may talk to you in Turkish.
- When a change affects another team member's area (see Team and ownership), say so explicitly in your answer.

Update this document whenever a decision changes, and move items from **OPEN** to **DECIDED** with the date.

## Project summary

Screen2Sleep AI is an Android assistant that, while the user is inside an app session late in the evening, predicts how much longer that session will last and shows what that may cost in sleep. It is a capstone and Samsung Innovation Campus hackathon project, linked to SDG 3 (Good Health and Well-being).

**Problem.** Late-evening phone use in bed, especially short video and social media, shortens sleep and delays sleep onset. Users tend to underestimate this cost.

**Target users.** University students and young adults aged 18+ with a fixed morning wake-up time. For them, every minute past bedtime comes directly out of sleep.

**Core idea.** The warning combines two parts:

- Use projected past the user's target bedtime (direct calculation from Model A).
- A possible extra delay in falling asleep (Model B).

The user-facing name for this is **"sleep opportunity at risk"**. Never call it "stolen sleep" or "minutes of sleep lost" in UI text or documents.

Example nudge: "This session often lasts another 15–30 minutes, which may take you past your bedtime. Take a break now?" The user always decides.

**Research questions.**

1. RQ1: How accurately can the remaining time of an ongoing app session be predicted from its elapsed time and context? (Model A)
2. RQ2: How much does pre-bedtime phone use increase sleep-onset latency within the same person? (Model B)
3. RQ3: How should an explainable, just-in-time warning that combines both predictions be designed?
4. RQ4: How can the system run on Android in line with KVKK and user autonomy?

**Out of scope.** No diagnosis or treatment claims. No blocking or hard limits. No content collection (only app identity or category, timestamps and durations). No server. No notifications after the target bedtime.

**Survey evidence (anonymous, n = 79, for the presentation only, not training data).** 68% use the phone in bed almost every night; 56% often or almost always stay longer than planned; 73% watch short video in bed. Among 61 people who checked their screen time, underestimation was four times more common than overestimation. 74% found the sample nudge useful, but only 27% said they would act on it.

## Current status

Research and planning are done; implementation is starting from an empty repository skeleton.

| Area | Status | Notes |
| --- | --- | --- |
| Literature review (4 themes, 20+ papers) | Done | In the project report and concept note |
| LSApp analysis | Done | Cleaning rules fixed, 213,028 sessions, baselines measured (see Model A) |
| Concept note and implementation plan | Submitted (20 Oct 2026) | Architecture diagram and technology stack included |
| Anonymous presentation survey | Done | n = 79; presentation only |
| GLOBEM access | Waiting | PhysioNet training completed by Büşra; approval expected any day |
| Code repository | Empty skeleton | Structure in Repository and conventions is a proposal |
| Model A code | In progress (`model-a`) | Session rules, features, baselines, Weibull/XGBoost AFT, export and parity cases in `ml/`; Deniz's prototype notebook reviewed |
| Model B code | Not started | Build on synthetic data until GLOBEM access arrives |
| Android app | Not started |  |
| Pilot (team members, 2 weeks, written consent) | Not started | Needs a working pilot build |

## Architecture

Training happens offline on a local machine; everything else runs on the phone, and only JSON parameter files cross between the two (DECIDED).

&#91;embedded content: Screen2Sleep architecture · offline training and on-device runtime, with owners\]

On the phone, Model A's remaining-time estimate feeds two things: the projected use past bedtime and the interface variable that Model B turns into a possible extra sleep-onset delay. Both reach the decision rule, which shows a nudge only when every condition holds. Each morning the diary (plus optional Health Connect data) updates the personal offsets of both models. Not drawn: the scheduler (WorkManager passive reads and the 60-minute evening mode), the Room database every component reads and writes, and the settings screen.

The two models are trained on different people and are never merged row-wise. The interface variable is the only link between them.

## Model A: remaining session time (LSApp)

Model A predicts how much longer an ongoing app session will last, as a median and a 25–75% range, for sessions that have already lasted 5 minutes.

**Dataset facts (DECIDED).**

| Item | Value |
| --- | --- |
| Source | github.com/aliannejadi/LSApp, file `lsapp.tsv.gz`; Aliannejadi et al. (2021), ACM TOIS 39(3) |
| Licence | No licence file; README asks for citation. Academic use only, do not redistribute |
| Size | 3,658,589 rows, 5 columns, tab-separated UTF-8, no missing values |
| Columns | `user_id`, `session_id`, `timestamp`, `app_name`, `event_type` |
| `event_type` | Opened 45.7%, Closed 45.6%, User Interaction 8.6%, Broken 0.1% |
| Users and period | 292 users, 2017-09-09 to 2018-05-17; median 5 days per user |
| Apps | 87 named apps, no category column; no TikTok |
| Timestamp | `YYYY-MM-DD HH:MM:SS`, 1 s resolution, no time zone |

`session_id` is a phone session, not an app session: 60.7% contain more than one app.

**Session reconstruction rules (DECIDED; reuse these exact rules on Android).**

1. Remove only consecutive exact duplicate rows. Removing all duplicates (59.7% of rows) artificially lengthens sessions.
2. Pair events per (`session_id`, `app_name`) in order: an Opened with no open session starts one; an Opened while open is ignored; the next Closed ends it. 98.3% of started sessions get a Closed.
3. Unmatched sessions are not dropped; treat them as right-censored, but only after checking how long they are known to have lasted. Do not treat `Broken` as automatically censored.
4. Merge re-entries into the same app by the same user within 30 s into one session. Result with rule 3 applied (`ml/model_a/sessions.py`, 23 Oct 2026): 221,843 sessions, median 26 s, 7.2% zero-second, 5.9% censored. The earlier figure of 213,028 sessions (median 28 s, 4.2% zero-second) is what you get when unmatched sessions are dropped, which rule 3 forbids; 595 of the censored sessions are known to last over 5 min.
5. Treat timestamps as UTC and shift to UTC−5 for time-of-day features; report unshifted results as a sensitivity check.

**Target (DECIDED).** For sessions that reach elapsed time t = 5 min, predict remaining time R = T − t. Prediction points at 15 and 30 min are also evaluated. Training also uses landmarks at 10 and 20 min; never below 5 min, since no nudge is shown there.

Almost no raw session lasts past 15 min before the 30 s merge (28 sessions, none past 30 min); long sessions exist only because of rule 4, so the merge gap is a critical parameter.

| Reached | Sessions | Median remaining (min) | Q1–Q3 (min) |
| --- | --- | --- | --- |
| 5 min | 9,337 | 2.0 | 0.7–4.3 |
| 15 min | 738 | 5.0 | 1.9–11.3 |
| 30 min | 140 | 10.1 | 3.9–28.1 |

**Baselines to beat (DECIDED).** Chronological split per user, first 80% train, last 20% test.

| Task | Test n | Person × app median MAE (min) | Global median MAE (min) |
| --- | --- | --- | --- |
| Remaining after 5 min | 1,653 | 3.06 | 3.15 |
| Remaining after 15 min | 144 | 7.15 | 7.74 |

Baseline formula: `max(0, personal median session length − elapsed)`. Second baseline: median remaining time of the person's past sessions that lasted longer than the current elapsed time. Fall back to app-level, then global statistics when personal data are thin.

The table above predates rule 3. Re-measured with `python -m ml.model_a.train` (23 Oct 2026), MAE in minutes at t = 5:

| Model | Chronological 80/20 (n = 2,013) | User-held-out, 5-fold |
| --- | --- | --- |
| Personal median length | 4.10 | 3.80 |
| Personal remaining (second baseline) | 3.29 | 2.97 |
| Weibull AFT | 3.22 | 3.01 |
| XGBoost AFT | 3.20 | 3.00 |

Weibull AFT ties the second baseline (slightly worse at 15 and 30 min) but has a well-calibrated 25–75% interval (coverage 0.50–0.52 vs 0.46). Whether it "clearly" beats the baseline is OPEN (see Fallbacks).

**Features (DEFAULT).** Elapsed time; app or category; hour of day; weekday or weekend; use so far today; personal history statistics. Compute history features only from data before the prediction moment.

**Models (DEFAULT).** Personal-median baseline → Cox (check proportional hazards) → Weibull AFT in `lifelines` → XGBoost with `survival:aft` objective. Only the Weibull AFT ships to the phone. XGBoost-AFT stays an offline benchmark unless it clearly wins. LSTM/GRU are future work only.

**Evaluation (DECIDED).**

- Split by time; keep all prediction points of one session in the same split.
- Add a user-held-out split for new-user performance.
- Report MAE and median absolute error in minutes on completed sessions, C-index for censored data, and coverage and width of the 25–75% interval.
- Report evening (21:00–01:00) and long sessions separately.

**Known limits.** Only 98 sessions exceed 30 min, so long sessions must be learned from the user's own data. 30+ min sessions are dominated by a reward app (Swagbucks, 38.6%); consider excluding or flagging it (OPEN).

## Model B: extra sleep-onset delay (GLOBEM)

Model B estimates how much pre-bedtime use above the person's own norm is associated with extra sleep-onset latency, and adapts that estimate to each user from their morning sleep data.

**Dataset facts (DECIDED).**

| Item | Value |
| --- | --- |
| Source | physionet.org/content/globem, version 1.0.0; Xu, Zhang et al. (2022), NeurIPS Datasets and Benchmarks |
| Licence | PhysioNet Credentialed Health Data License 1.5.0: academic use only, no redistribution, no training of commercial systems |
| Sample | Undergraduates at one US university; INS-W\_1 to INS-W\_4 (2018–2021): 155, 218, 137, 195 participants; 497 unique people |
| Period | 10 weeks each spring, about 77.5 days per person per year |
| Devices | AWARE phone app (iOS and Android); Fitbit Flex2 (2018–2019), Inspire2 (2020–2021) |
| Format | Daily RAPIDS features in CSV, indexed by `pid` and `date` |

**Variables (DEFAULT; exact RAPIDS column names are OPEN until the data are opened).** The names below are short forms used in the report, not literal column names.

| Role | Variable | Missing (paper) |
| --- | --- | --- |
| Input | Evening (18–24) screen `sumduration`, `countepisode` | 14.4% |
| Input | `firstbedtime`, `lastbedtime` | 36.3% |
| Target, candidate 1 | `sumdurationtofallasleep` (sleep-onset latency) | 35.6% |
| Target, candidate 2 | Time awake in bed = `sumdurationinbed − sumdurationasleep` | 34.5–35.6% |
| Backup target | `avgefficiency` | 36.3% |
| Context | Weekday/weekend, cohort (pre/post COVID), platform | – |

**Pre-registered analysis plan (DECIDED; do not change after seeing results).**

1. Date alignment: check whether a sleep row on date D belongs to the night starting or ending on D. Compare sleep(D) with 00–06 screen use on D and D+1; the more negative correlation is the correct alignment.
2. Target rule: if `sumdurationtofallasleep` is 0 on more than half of nights, use time awake in bed instead.
3. Descriptives per cohort: people, person-days, nights with both screen and sleep data, distributions, bedtime by weekday/weekend.
4. Spearman correlation of evening screen time and target at three levels: raw, within-person (centred on the person's mean) and between-person.
5. Mixed model (below), compared with the person's mean latency as baseline.
6. Sensitivity: the same model with 00–06 screen use (reverse causation check); Android only; cohorts 1–2 vs 3–4 separately.
7. Privacy: analysis on Büşra's local machine only; report aggregates only; density plots with at least 5 observations per cell, no scatter plots.

**Mixed model (DEFAULT, `statsmodels` MixedLM).**

```latex
y_{ij} = \beta_0 + \beta_1\,(u_{ij} - \bar u_i) + \beta_2\,\bar u_i + \beta_3\,\mathrm{weekend}_{ij} + \beta_4\,\mathrm{cohort}_i + b_i + \varepsilon_{ij}, \quad b_i \sim N(0, \tau^2),\; \varepsilon_{ij} \sim N(0, \sigma^2)
```

Here u is evening use in 10-minute units, i is the person and j the night. Add a random slope on the within-person term only if it converges. β1 is the number used at runtime.

**On-device personalisation (DEFAULT).** Each morning, update the person's offset with the closed-form normal–normal rule, where e is observed latency minus the population prediction and n is the number of valid nights:

```latex
\hat b = \frac{\sum_{k=1}^{n} e_k}{n + \sigma^2/\tau^2}, \qquad \operatorname{Var}(b \mid e) = \frac{1}{n/\sigma^2 + 1/\tau^2}
```

With few nights the estimate stays near the population value. Do not promise full personalisation after a fixed number of weeks.

**Until GLOBEM access arrives (DECIDED).** Build and test the whole pipeline on synthetic data with the same shape: `pid`, `date`, cohort, weekday, evening use, bedtime, target with realistic missingness (about 35%) and many zeros. Generate it from known β, τ² and σ², then check that the pipeline recovers them. Never commit real GLOBEM data, and never paste real GLOBEM rows into an AI chat.

## Android app

The app is native Kotlin, runs every step on the device and has no backend.

**Platform (DEFAULT).** Kotlin; Jetpack Compose; minSdk 28 (lowest level Health Connect supports); targetSdk = latest stable at project start (OPEN); Kotlin coroutines; Room (SQLite) for local data; Jetpack DataStore for settings; kotlinx.serialization for the parameter JSON; JUnit for tests. No ML runtime (no LiteRT, no ONNX): the models are a few lines of arithmetic.

**Components and owners.**

| Component | Owner | What it does |
| --- | --- | --- |
| Usage logging | Yusuf | Reads timestamped foreground events with `UsageStatsManager.queryEvents()` after the user grants usage access in system settings. Stores the last successful read time and de-duplicates. A revoked permission or failed read is stored as missing data, never as zero use. |
| Session builder | Yusuf | Applies the LSApp rules to live events (pairing, 30 s merge). App-internal screen changes and short switches must not create new sessions; exact rules for screen-off and brief app switches are OPEN, to be settled on pilot data. |
| Scheduler and evening mode | Yusuf | Passive: WorkManager batch reads during the day (minimum period 15 min, not exact; never use it for live tracking). Evening: more frequent checks in a 60-minute window before target bedtime. Android 12+ blocks starting a foreground service from the background, so provide a one-tap user start when auto-start fails. Polling interval is OPEN. |
| Model A runtime | Yusuf | Kotlin Weibull AFT: median and 25–75% remaining time (formula in Parameter contract). |
| Interface variable | Yusuf (produces), Yaren (consumes) | Evening use so far + Model A median remaining − the person's mean evening use, in 10-minute units. This is a Kotlin interface both sides code against. |
| Model B runtime | Yaren | Population β plus personal offset → possible extra latency with an uncertainty range. |
| Morning diary | Yaren | Primary sleep measure, adapted from the Consensus Sleep Diary: time into bed, time trying to sleep, minutes to fall asleep, number of awakenings, final wake time, quality (1–5). Must take under a minute. |
| Health Connect | Yaren | Optional supporting data: `SleepSessionRecord` with `READ_SLEEP`. Request background or history permissions only if a feature truly needs them. |
| Personalisation job | Yaren | Morning WorkManager job that updates the Model B personal offset from the diary and Health Connect, and the Model A offset from the phone's own sessions (see Model A personal offset). |
| Decision rule and nudges | Yaren | See rules below. Needs `POST_NOTIFICATIONS` on Android 13+. |
| Settings | Yaren | Target bedtime; separate consents for usage access, notifications and Health Connect; opt-out; one-tap delete of all data. |

**Decision rule (DECIDED principles, thresholds OPEN).** Show a nudge only if all hold:

- Inside the evening window and before the target bedtime. Nothing after bedtime.
- An app session is active and has reached the minimum elapsed time (5 min by default).
- Enough personal or population data exist and the predicted range is narrow enough.
- The per-evening nudge cap is not reached and the same risk was not already flagged.
- The user has not marked the session "important" or silenced tonight.

Otherwise stay silent.

**Nudge wording rules (DECIDED).**

- Use ranges and hedged language: "often lasts another 15–30 minutes", "may take you past your bedtime".
- Never use clinical, threatening or unvalidated claims: no "you are addicted", "put the phone down now", "your deep sleep will drop 30%", no fear messages.
- No red alarm scores, streaks or rewards. Silencing is never scored as a failure.
- Actions on every nudge: dismiss, "this session is important", silence tonight. Log the response locally for evaluation.

**Pilot metrics to log locally.** Nudge shown and seen; session ended within 5/10/15 min; app reopened; daily nudge count; silencing; next-morning diary latency; interval coverage; extra battery use, event capture delay, missing-event rate and inference time.

## Parameter contract (Python → Kotlin)

Models are trained in Python and shipped to the phone as JSON parameter files inside the pilot APK; this JSON is the only interface between the ML and mobile sub-teams. The shape below is a DEFAULT; changing a field name or unit requires agreement from both the model owner and the mobile owner.

**Rules (DECIDED).**

- All durations in minutes, all times local time.
- Every file has `schema_version`, `model`, `trained_on`, `created` and `feature_spec`, so Kotlin can reject a file it does not understand.
- Feature encoding (categories, scaling, clipping) lives in `feature_spec`, never hard-coded on only one side.
- No raw records, user ids or row-level data in any parameter file.
- GLOBEM-derived files go only into the non-public pilot build. A public build would use literature-based values instead.
- Parameters change only through a new app build (no server).

**Model A file (`params/model_a.json`).** Written by `python -m ml.export.model_a`; the real file in the repo is the reference, the example below only shows the shape. `lifelines` WeibullAFTFitter gives λ = exp(β·x) and ρ = exp(γ), with survival S(r) = exp(−(r/λ)^ρ) for the remaining time r.

```json
{
  "schema_version": 1,
  "model": "weibull_aft",
  "trained_on": "LSApp",
  "created": "2026-11-01",
  "min_elapsed_min": 5,
  "feature_spec": [
    {"name": "log_elapsed_min", "type": "numeric", "mean": 0.0, "std": 1.0},
    {"name": "hour_of_day", "type": "cyclic", "period": 24},
    {"name": "is_weekend", "type": "binary"},
    {"name": "app_category", "type": "one_hot", "levels": ["short_video", "social", "messaging", "video", "other"]}
  ],
  "lambda_coef": {"intercept": 0.0},
  "rho_log": 0.0,
  "personal": {"type": "gamma_frailty", "prior_shape": 30.0, "update_landmark_min": 5}
}
```

The numbers are placeholders and the feature list is an example. The current list is in the generated file: elapsed time, hour (sin/cos), weekend, category, use so far today, gap since the previous session and three personal history features. Each numeric entry carries `mean`, `std` and, for history features, the `fill` value used when the user has no history.

The model is a landmark model: it predicts the remaining time R directly, with elapsed time as a feature (it is not a model of total duration conditioned on T > t). Kotlin computes the q-th quantile of remaining time in closed form; q = 0.5 gives the median and q = 0.25 / 0.75 the displayed range:

```latex
r_q = \lambda\,\bigl(-\ln(1-q)\,/\,\theta\bigr)^{1/\rho}
```

**Model A personal offset (DEFAULT, `ml/model_a/personal.py`).** θ is a per-user multiplier on the Weibull hazard with a Gamma(a, a) prior, a = `personal.prior_shape`. The phone keeps two numbers per user, `n_events` and `exposure`, both starting at 0, so θ = 1 and the prediction equals the population model. When a session that reached 5 min is over, with R its remaining minutes after 5 min and λ the value computed at that 5-min moment: `exposure += (R/λ)^ρ`, and `n_events += 1` if the session was seen to end (a censored session adds exposure only). Then θ = (a + n_events) / (a + exposure); θ < 1 means the user's sessions run longer than the model expects. The update needs no diary data and can run when the session ends or in the morning job. Measured with an online update (26 Oct 2026): MAE at t = 5 falls from 3.22 to 3.18 (chronological) and from 3.01 to 2.96 (user-held-out), at t = 30 from 14.1 to 12.5 (chronological). The estimated frailty variance 1/a is about 0.03, small because the history features already carry most of the personal signal.

**Model B file (`params/model_b.json`, DEFAULT shape).** Fields: `fixed_effects` (`intercept`, `within_use_per_10min`, `between_use_per_10min`, `weekend`), `tau2`, `sigma2`, `target` (`"sleep_onset_latency"` or `"time_awake_in_bed"`), `use_unit_min: 10`, plus the common header fields. Cohort is set to a fixed reference level at runtime.

**Parity tests (DECIDED).** For each model, Python writes `parity/model_x_cases.json`: about 200 input vectors with the expected outputs. A Kotlin JUnit test loads the same file and must match within 1e-6 relative error. Run it before every pilot build and whenever either side changes.

## Repository and conventions

The repository is a private GitHub monorepo that currently holds only a skeleton; the layout below is a DEFAULT proposal to adopt or adjust in the first week.

```text
screen2sleep/
├── README.md
├── docs/                    # this context doc, decisions log, diagrams
├── shared/
│   └── app_categories.json  # app package/name → category, used by Python AND Kotlin
├── ml/
│   ├── common/              # IO, time-zone handling, metrics, export helpers
│   ├── model_a/             # LSApp: sessions.py, features.py, train.py, evaluate.py
│   ├── model_b/             # GLOBEM: prepare.py, synthetic.py, mixed_model.py, evaluate.py
│   ├── export/              # writes params/*.json and parity/*.json
│   ├── notebooks/           # exploration only; logic lives in .py modules
│   ├── tests/               # pytest
│   └── requirements.txt
├── data/                    # git-ignored; local copies of datasets only
└── android/
    └── app/src/main/
        ├── assets/params/   # model_a.json, model_b.json (pilot build only)
        └── java/.../        # usage/, session/, model/, diary/, notify/, settings/, data/
```

**Rules (DECIDED).**

- `data/`, any `*.tsv.gz`, any GLOBEM CSV and any pilot export are git-ignored. The repo holds code only.
- Analysis runs locally (Jupyter or VS Code). No Google Colab or other cloud notebooks for GLOBEM.
- The category mapping in `shared/app_categories.json` is the single source for both sides; LSApp has no category column, so the mapping is built by hand (OPEN: category list).
- Session rules exist twice (Python and Kotlin) and must stay identical; a shared fixture of raw events with expected sessions is tested on both sides.

**Conventions (DEFAULT).**

- Python 3.11, pandas, NumPy, lifelines, xgboost, statsmodels, scikit-learn, matplotlib, pytest. Pin versions in `requirements.txt`. Fix random seeds.
- Python style: type hints, small pure functions, `black` + `ruff`.
- Kotlin style: official Kotlin conventions, `ktlint`; model code in plain Kotlin with no Android imports so it runs in JVM unit tests.
- Units in names: `elapsed_min`, `bedtime_local`, `use_10min`.
- Commit messages in English, imperative mood.

**Branching (DECIDED, 23 Oct 2026).** Three long-lived team branches sit under `main`: one per model pair and one shared mobile branch. Nobody commits directly to `main`.

| Branch | Who works here | Folders it owns |
| --- | --- | --- |
| `main` | Nobody directly; only merges from the team branches | Stable, demo-ready state |
| `model-a` | Deniz, Yusuf (LSApp pair) | `ml/model_a/`, `ml/common/`, Model A export, `params/model_a.json`, `parity/model_a_cases.json` |
| `model-b` | Büşra, Yaren (GLOBEM pair) | `ml/model_b/`, Model B export, `params/model_b.json`, `parity/model_b_cases.json` |
| `mobile` | Yusuf, Yaren (mobile owners) | `android/` |

Bensu (P1) works on `docs/` and report files through a short branch off `main`.

Workflow:

1. Start each task on a short branch off the matching team branch: `model-a-<short-name>`, `model-b-<short-name>` or `mobile-<short-name>` (for example `model-a-sessions`, `mobile-usage-logging`). Use a dash, not a slash: git cannot create `model-a/sessions` while a branch called `model-a` exists.
2. Open a pull request into the team branch; one teammate reviews it.
3. When a milestone works end to end, open a pull request from the team branch into `main`.
4. Changes to `shared/`, `params/` or `parity/`, or to this document, need a review from the other sub-team as well.
5. Before starting new work, pull the latest `main` into your team branch so both sides stay on the same parameter contract.
6. Each person stays inside their branch's folders; a change in the other team's folders goes through that team's branch.

## Hard rules

These rules come from dataset licences, Turkish data-protection law (KVKK, Law No. 6698) and the project's ethics section; an assistant must refuse or flag any request that breaks them.

**Data and licences.**

- GLOBEM data never leave the credentialed member's (Büşra's) computer: no upload to cloud folders, code repositories, Colab or AI tools, including this chat. Only aggregate statistics may be shared. No re-identification attempts. Delete at project end.
- PhysioNet credentials are never shared.
- LSApp: academic use with citation; do not redistribute the raw file.
- When debugging GLOBEM code with an AI assistant, use synthetic rows or column names only.

**User data in the app.**

- Sleep and night-time use are treated as health data under KVKK.
- Collect only durations, timestamps and app identity or category. Never screen content, messages, keystrokes, location, microphone or camera.
- Separate, revocable consent per data source; an information notice before collection; 18+ only.
- All processing on the device; no backend, analytics SDK or crash reporter that sends user data.
- One-tap deletion of all local data.
- Pilot data leave the phone only through a user-initiated, pseudonymised export under written consent.

**Claims and wording.**

- No diagnosis, treatment or causal claims ("you will lose 30 minutes of sleep"). Model B shows an association with uncertainty.
- Use "problematic use" descriptively; never call a user addicted.
- For persistent sleep problems or loss of control, the app may offer optional referral to a doctor or psychologist and YEDAM (115); it never gives treatment advice itself.
- No notifications after the target bedtime.

## Team and ownership

Five people own five areas, split into an LSApp pair (Model A) and a GLOBEM pair (Model B), each with one model owner and one mobile owner.

| Role | Person | Owns | Coordinates with |
| --- | --- | --- | --- |
| P1 General and coordination | Bensu | Report skeleton and merging, Overview and Data Collection sections, calendar, ethics and KVKK texts, pilot organisation, final report and presentation | Everyone |
| P2 Model A, model | Deniz | LSApp cleaning, feature engineering, training and evaluation (baseline, Cox, AFT, XGBoost), `params/model_a.json` | Yusuf |
| P3 Model A, mobile | Yusuf | EDA and plot support; usage logging, session builder, evening mode, Model A runtime in Android | Deniz, Yaren |
| P4 Model B, model (PhysioNet credentialed) | Büşra | GLOBEM preparation, mixed model, personalisation maths; synthetic-data pipeline until approval; `params/model_b.json` | Yaren |
| P5 Model B, mobile | Yaren | Text and analysis-plan support; morning diary, notifications, settings, Model B runtime in Android | Büşra, Yusuf |

Cross-team touch points: the interface variable (Yusuf produces, Yaren consumes), `shared/app_categories.json` (Deniz and Yusuf), session rules (Deniz and Yusuf), each parameter file and its parity test (model owner and mobile owner), and anything shown to users (Bensu checks wording and consent).

## Open decisions and fallbacks

These items are expected to be settled by trial and error during development; until then, code them as configurable values and use the proposal.

| Open decision | Current proposal | Decided by |
| --- | --- | --- |
| Model A feature list | Elapsed time, category, hour, weekend, use so far today, personal median | Deniz |
| App category list and mapping | short\_video, social, messaging, video, other | Deniz + Yusuf |
| Swagbucks-type reward apps in training | Exclude, report with and without | Deniz |
| Model B target | Rule in the analysis plan (latency, else time awake in bed) | Büşra, after opening GLOBEM |
| Exact GLOBEM column names | Confirm from data dictionary | Büşra |
| Random slope in Model B | Only if it converges | Büşra |
| Session rules on Android (screen off, brief switches) | Same 30 s merge as LSApp, tuned on pilot data | Yusuf + Deniz |
| Evening polling interval | 1 min while a session is active (check battery) | Yusuf |
| Evening mode start | Try automatic start; one-tap manual start as fallback | Yusuf |
| Nudge thresholds: min elapsed, max range width, cap per evening | 5 min; to tune; 2 per evening | Yaren + team |
| Nudge wording variants | Test hedged range wording vs a firmer variant in the pilot | Yaren + Bensu |
| targetSdk, package name | Latest stable; to agree | Yusuf + Yaren |
| Pilot test devices | Team members' own Android phones, at least two manufacturers | Bensu |

**Fallbacks (DECIDED).**

- GLOBEM access delayed → Model B starts from literature-based values (about +10 min latency in a lab study, Chang et al., 2015) with wide uncertainty, then personalises from pilot diary data.
- Sleep-onset latency mostly zero in GLOBEM → switch target to time awake in bed.
- Model A does not beat the personal-median baseline → ship the baseline and say so honestly.
- Model B not reliable → the nudge shows only projected use past bedtime.
- Automatic evening start blocked by the OS or by manufacturer battery policies → one-tap manual start.
- No wearable → the morning diary alone provides sleep labels.

## Glossary and starter prompts

Use these terms consistently in code and text, and start a new AI chat with the matching prompt below this document.

| Term | Meaning |
| --- | --- |
| App session | One continuous foreground use of one app, after the 30 s merge rule |
| Elapsed time (t) | Minutes the current session has already lasted |
| Remaining time (R) | Minutes the session will still last; R = T − t |
| Evening window | The 60 minutes before the user's target bedtime |
| Interface variable | Evening use so far + predicted remaining − personal mean evening use, in 10-minute units |
| Sleep-onset latency (SOL) | Minutes from trying to sleep to falling asleep |
| Sleep opportunity at risk | User-facing name for projected use past bedtime plus possible extra SOL |
| Personal offset | Person-specific adjustment updated each morning by the Bayesian rule |
| JITAI | Just-in-time adaptive intervention (Nahum-Shani et al., 2018) |
| Parity test | Same inputs through Python and Kotlin; outputs must match |

**Starter prompts (copy, then fill the brackets).**

- Deniz: "Using the context above, write `ml/model_a/sessions.py` that applies the LSApp session rules and returns one row per session with start, end, duration\_min and a censored flag. Include pytest tests on a small hand-made event table. My current task: \[task\]."
- Yusuf: "Using the context above, implement the Android usage logging and session builder in Kotlin with `UsageStatsManager.queryEvents()`, Room storage and the same session rules as the Python side. Keep the logic in plain Kotlin so it is unit-testable. My current task: \[task\]."
- Büşra: "Using the context above, write `ml/model_b/synthetic.py` that generates GLOBEM-shaped synthetic data from known β, τ² and σ², and a script that fits the mixed model and checks parameter recovery. Do not ask me for real GLOBEM rows. My current task: \[task\]."
- Yaren: "Using the context above, build the morning diary screen in Jetpack Compose and the morning personalisation job that applies the Bayesian offset update from `params/model_b.json`. My current task: \[task\]."
- Bensu: "Using the context above, draft \[consent text / pilot protocol / presentation section\] in line with the hard rules and the wording rules. My current task: \[task\]."
