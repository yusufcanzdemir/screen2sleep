"""Feature selection for Model A (Weibull AFT + personal offset) without touching the test data.

Selection uses an inner validation split inside the chronological training data (the last 20% of each
user's training sessions). Two methods: drop-one-group ablation and backward elimination on validation
MAE. The selected set is then compared with the full set once on the outer test splits.

Run from the repo root:  python -m ml.model_a.feature_selection
"""

from __future__ import annotations

import json
from pathlib import Path

import numpy as np
import pandas as pd

from ml.model_a import evaluate as ev
from ml.model_a.features import build_snapshots, feature_names
from ml.model_a.sessions import build_sessions, load_events
from ml.model_a.train import DATA, fit_scaler, fit_weibull, personal_weibull_quantiles, transform, weibull_params

OUT = Path("docs/refinement/feature_selection.json")
_, CATS = feature_names()
GROUPS = {
    "log_elapsed_min": ["log_elapsed_min"],
    "hour (sin, cos)": ["hour_sin", "hour_cos"],
    "is_weekend": ["is_weekend"],
    "log_use_today_min": ["log_use_today_min"],
    "log_gap_prev_min": ["log_gap_prev_min"],
    "hist_log_n": ["hist_log_n"],
    "hist_app_mean_logD": ["hist_app_mean_logD"],
    "hist_lm_logR": ["hist_lm_logR"],
    "category (9 dummies)": [c for c in CATS if c.startswith("cat_")],
}


def columns(groups: list[str]) -> list[str]:
    return [c for g in groups for c in GROUPS[g]]


def predict(groups: list[str], tr: pd.DataFrame, te: pd.DataFrame) -> np.ndarray:
    scaler = fit_scaler(tr)
    cols = columns(groups)
    Xtr, Xte = transform(tr, scaler)[cols], transform(te, scaler)[cols]
    q, _ = personal_weibull_quantiles(*weibull_params(fit_weibull(Xtr, tr)), tr, Xtr, te, Xte)
    return q


def score(q: np.ndarray, te: pd.DataFrame) -> dict:
    t5 = (te.t == 5).to_numpy()
    allm = ev.metrics(q, te)
    return {"mae_t5": ev.metrics(q[t5], te[t5])["mae"], "mae_all": allm["mae"], "c_index_all": allm["c_index"],
            "coverage_all": allm["coverage"]}


def split_by_sessions(L: pd.DataFrame, s_part: pd.DataFrame) -> tuple[pd.DataFrame, pd.DataFrame]:
    m = L.sid.isin(s_part.sid).to_numpy()
    return L[m].reset_index(drop=True), L[~m].reset_index(drop=True)


def main() -> None:
    s = build_sessions(load_events(DATA))
    s["sid"] = np.arange(len(s))
    L = build_snapshots(s)

    s_train = s[ev.chronological_split(s)]
    L_train, L_test = split_by_sessions(L, s_train)
    s_inner = s_train[ev.chronological_split(s_train)]
    L_fit, L_val = split_by_sessions(L_train, s_inner)
    print(f"inner fit: {len(L_fit)} snapshots | validation: {len(L_val)} | outer test: {len(L_test)}")

    all_groups = list(GROUPS)
    full_q = predict(all_groups, L_fit, L_val)
    full = score(full_q, L_val)
    print("full model (validation):", {k: round(v, 4) for k, v in full.items()})

    # 1) Drop-one-group ablation on validation, with a user-cluster bootstrap of the MAE change.
    ablation = []
    for g in all_groups:
        q = predict([x for x in all_groups if x != g], L_fit, L_val)
        sc = score(q, L_val)
        d, lo, hi = ev.bootstrap_mae_diff(q, full_q, L_val)
        ablation.append({"dropped": g, **sc, "mae_change": d, "ci_lo": lo, "ci_hi": hi})
        print(f"drop {g:22s} MAE all {sc['mae_all']:.4f} (change {d:+.4f} [{lo:+.4f}, {hi:+.4f}]) "
              f"C {sc['c_index_all']:.4f}")

    # 2) Backward elimination: drop the group whose removal lowers validation MAE most, while any does.
    current, path = list(all_groups), [{"removed": None, **full}]
    best = full["mae_all"]
    while len(current) > 1:
        trials = {g: score(predict([x for x in current if x != g], L_fit, L_val), L_val) for g in current}
        g, sc = min(trials.items(), key=lambda kv: kv[1]["mae_all"])
        if sc["mae_all"] >= best:
            break
        current.remove(g)
        best = sc["mae_all"]
        path.append({"removed": g, **sc})
        print(f"backward: remove {g} -> validation MAE all {best:.4f}")
    print("selected groups:", current)

    # 3) One comparison of the selected and the full set on the outer test splits.
    final = {}
    for name, groups in (("full", all_groups), ("selected", current)):
        q = predict(groups, L_train, L_test)
        final[name] = {"chronological": score(q, L_test), "q": q}
        folds = [score(predict(groups, L.iloc[itr], L.iloc[ite]), L.iloc[ite]) for itr, ite in ev.user_folds(L)]
        final[name]["user_held_out"] = {k: float(np.mean([f[k] for f in folds])) for k in folds[0]}
    d, lo, hi = ev.bootstrap_mae_diff(final["selected"]["q"], final["full"]["q"], L_test)
    for name in final:
        print(name, "chronological:", {k: round(v, 4) for k, v in final[name]["chronological"].items()},
              "| user-held-out:", {k: round(v, 4) for k, v in final[name]["user_held_out"].items()})
    print(f"selected - full, chronological test MAE all: {d:+.4f} [{lo:+.4f}, {hi:+.4f}]")

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps({
        "sizes": {"inner_fit": len(L_fit), "validation": len(L_val), "outer_test": len(L_test)},
        "full_validation": full, "ablation": ablation, "backward_path": path, "selected_groups": current,
        "test": {n: {k: v for k, v in final[n].items() if k != "q"} for n in final},
        "test_selected_minus_full": {"mae_all": d, "ci_lo": lo, "ci_hi": hi},
    }, indent=2, default=float), encoding="utf-8")


if __name__ == "__main__":
    main()
