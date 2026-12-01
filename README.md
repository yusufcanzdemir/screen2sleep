# Screen2Sleep AI

An Android assistant that predicts how much longer a late-evening app session will last and shows the sleep opportunity at risk. Read the [project context document](Screen2Sleep%20AI%20—%20Project%20Context%20for%20AI%20Assistants.md) first: it holds the decisions, rules and task split.

## 1. Clone the repo and switch to your branch

```bash
git clone https://github.com/yusufcanzdemir/screen2sleep.git
cd screen2sleep
git checkout model-a
git checkout model-b
git checkout mobile
```

Start each task on a short branch off your team branch, then open a pull request back into the team branch when it is done:

```bash
git checkout model-a
git pull
git checkout -b model-a-sessions
```

Use a dash in task branch names (`model-a-sessions`, `mobile-usage-logging`), not a slash: git cannot create `model-a/sessions` while the `model-a` branch exists.

Nobody commits directly to `main`. See the **Branching** section of the context document for details.

## 2. Python environment (model side)

We use Python 3.11.

```bash
python -m venv .venv
# Windows
.venv\Scripts\activate
# macOS / Linux
source .venv/bin/activate

pip install -r ml/requirements.txt
```

Run everything from the repo root:

```bash
python -m pytest ml/tests          # session rules + parity checks
python -m ml.model_a.sessions      # rebuild LSApp app sessions, print counts
python -m ml.model_a.train         # baselines vs Weibull AFT vs XGBoost AFT
python -m ml.export.model_a        # write params/model_a.json and parity/model_a_cases.json
```

## 3. Data

Data files **never** go into the repo. The `data/` folder at the repo root is git-ignored; keep everything local. (The rule is `/data/`, anchored to the root, so the app's Kotlin `data` package is still tracked.)

- **LSApp (Model A):** download `lsapp.tsv.gz` from [github.com/aliannejadi/LSApp](https://github.com/aliannejadi/LSApp) and put it in `data/lsapp/`.
- **GLOBEM (Model B):** stays on Person4's computer only. It is never shared with anyone else, uploaded to the cloud or pasted into AI tools. Everyone else works with synthetic data.

## 4. Android environment (mobile side)

- Latest stable Android Studio
- Kotlin + Jetpack Compose, minSdk 28
- A real Android phone for testing (usage access and Health Connect are limited on the emulator)

The project lives in the `android/` folder. In Android Studio, choose **Open** and select that folder.

```bash
cd android
./gradlew test                 # :core parity + rule tests, :app unit tests
./gradlew :app:assembleDebug   # debug APK
./gradlew :app:assembleRelease # release APK (signed when android/keystore.properties exists)
```

## 5. Deployment and CI

The app is deployed on the device as a signed APK, published as a GitHub Release. Building, signing, releasing and installing are described in [DEPLOYMENT.md](DEPLOYMENT.md). GitHub Actions ([.github/workflows/android.yml](.github/workflows/android.yml)) runs the Python and Kotlin tests and builds the APK on every push to `main` and every pull request.

## 6. Using an AI assistant

When you start a new chat, paste the whole context document and write your task below it. The end of the document has a starter prompt for each team member. Never paste real GLOBEM rows into any chat.
