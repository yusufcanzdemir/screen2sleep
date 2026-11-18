"""Write parity/model_a_feature_cases.json: synthetic sessions and the Model A features Python computes for them.

The Kotlin FeatureBuilder must reproduce every feature from the same sessions. Nothing here comes from LSApp
rows: the sessions are drawn at random with LSApp app names so the category mapping is exercised too.

Run from the repo root:  python -m ml.export.model_a_features
"""

from __future__ import annotations

import json
from pathlib import Path

import numpy as np
import pandas as pd

from ml.model_a.features import HISTORY, LANDMARKS_MIN, NUMERIC, build_snapshots, load_categories

ROOT = Path(__file__).resolve().parents[2]
SEED = 5
N_SESSIONS = 900
N_CASES = 250


def synthetic_sessions(seed: int = SEED, n: int = N_SESSIONS) -> pd.DataFrame:
    rng = np.random.default_rng(seed)
    app2cat, _, _ = load_categories()
    apps = sorted(app2cat)[:40] + ["Some Unknown App"]
    t = pd.Timestamp("2026-03-02 07:00:00")  # a Monday, so weekends occur
    rows = []
    for i in range(n):
        t += pd.Timedelta(seconds=int(rng.exponential(25 * 60)) + 1)
        dur_s = int(np.exp(rng.normal(4.6, 1.5)))  # median ~100 s, long tail past 30 min
        start = t
        if i > 0 and rng.random() < 0.05:  # a few sessions start before the previous one ended
            start = rows[-1]["start"] + pd.Timedelta(seconds=int(rng.integers(5, 60)))
        end = start + pd.Timedelta(seconds=dur_s)
        rows.append({"user_id": "u", "app_name": str(rng.choice(apps)), "start": start, "end": end,
                     "event": int(rng.random() > 0.06)})
        t = max(t, end)
    s = pd.DataFrame(rows)
    s["duration_s"] = (s.end - s.start).dt.total_seconds()
    s["duration_min"] = s.duration_s / 60
    s["local_start"] = s.start
    s["sid"] = np.arange(len(s))
    return s


def ms(ts: pd.Timestamp) -> int:
    return int(ts.value // 1_000_000)  # naive timestamps are read as UTC on the Kotlin side


def main() -> None:
    s = synthetic_sessions()
    L = build_snapshots(s)
    rng = np.random.default_rng(SEED)
    picks = rng.choice(len(L), size=min(N_CASES, len(L)), replace=False)
    app2cat, _, default_cat = load_categories()
    cases = []
    for i in sorted(picks):
        row = L.iloc[i]
        expected = {}
        for f in NUMERIC:
            v = row[f]
            expected[f] = None if (f in HISTORY and pd.isna(v)) else float(v)
        expected["is_weekend"] = float(row.is_weekend)
        cases.append({"session": int(row.sid), "t": int(row.t), "expected": expected,
                      "category": app2cat.get(row.app_name, default_cat)})
    out = {
        "schema_version": 1,
        "zone": "UTC",
        "rel_tol": 1e-9,
        "landmarks_min": LANDMARKS_MIN,
        "sessions": [{"app": r.app_name, "start_ms": ms(r.start), "end_ms": ms(r.end), "ended": bool(r.event)}
                     for r in s.itertuples()],
        "cases": cases,
    }
    (ROOT / "parity" / "model_a_feature_cases.json").write_text(json.dumps(out, indent=1) + "\n")
    print(f"{len(cases)} feature cases from {len(s)} synthetic sessions "
          f"({int(L.hist_lm_logR.isna().sum())} snapshots without landmark history)")


if __name__ == "__main__":
    main()
