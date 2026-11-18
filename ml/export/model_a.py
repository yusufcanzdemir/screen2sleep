"""Write params/model_a.json and parity/model_a_cases.json from a Weibull AFT fit on all LSApp data.

Run from the repo root:  python -m ml.export.model_a
Parity inputs are synthetic draws, not LSApp rows, so no row-level data leave the machine.
"""

from __future__ import annotations

import json
from datetime import date
from pathlib import Path

import numpy as np
import pandas as pd

from ml.model_a import evaluate as ev
from ml.model_a import personal
from ml.model_a.features import HISTORY, LANDMARKS_MIN, build_snapshots, feature_names, load_categories
from ml.model_a.sessions import MERGE_GAP_S, UTC_OFFSET_H, build_sessions, load_events
from ml.model_a.train import DATA, SEED, fit_scaler, fit_weibull, transform, weibull_lambda, weibull_params

ROOT = Path(__file__).resolve().parents[2]
N_CASES = 200

DEFINITIONS = {
    "log_elapsed_min": "ln(minutes the current app session has lasted)",
    "hour_sin": "sin(2*pi*local_hour/24) at the prediction moment, local_hour fractional",
    "hour_cos": "cos(2*pi*local_hour/24) at the prediction moment, local_hour fractional",
    "log_use_today_min": "ln(1 + minutes of earlier app sessions today, counting only time before this session "
                         "started (an earlier session still open at that point contributes its minutes so far))",
    "log_gap_prev_min": "ln(1 + minutes since the user's previous app session ended)",
    "hist_log_n": "ln(1 + number of the user's earlier app sessions)",
    "hist_app_mean_logD": "mean ln(1 + duration_s) over the user's earlier completed (seen to end) sessions of the "
                          "same app",
    "hist_lm_logR": "mean ln(remaining minutes) over the user's earlier completed sessions that reached this elapsed "
                    "landmark and had ended before the prediction moment",
    "is_weekend": "1 if the local day at the prediction moment is Saturday or Sunday",
}


def build_params(scaler: dict, lambda_coef: dict, rho_log: float, prior_shape: float) -> dict:
    num, _ = feature_names()
    _, cats, default_cat = load_categories()
    spec = [{"name": c, "type": "numeric", "mean": scaler["mean"][c], "std": scaler["std"][c],
             "fill": scaler["fill"].get(c), "definition": DEFINITIONS[c]} for c in num]
    spec.append({"name": "is_weekend", "type": "binary", "definition": DEFINITIONS["is_weekend"]})
    spec.append({"name": "category", "type": "one_hot", "prefix": "cat_", "levels": cats,
                 "reference": default_cat, "mapping": "shared/app_categories.json"})
    return {
        "schema_version": 1,
        "model": "weibull_aft",
        "trained_on": "LSApp",
        "created": date.today().isoformat(),
        "target": "remaining_min",
        "min_elapsed_min": 5,
        "landmarks_min": LANDMARKS_MIN,
        "session_rules": {"merge_gap_s": MERGE_GAP_S, "utc_offset_h": UTC_OFFSET_H},
        "feature_spec": spec,
        "lambda_coef": {("intercept" if k == "Intercept" else k): float(v) for k, v in lambda_coef.items()},
        "rho_log": rho_log,
        "personal": {
            "type": "gamma_frailty",
            "prior_shape": prior_shape,
            "update_landmark_min": personal.UPDATE_LANDMARK_MIN,
            "update": "when a session that reached update_landmark_min is over (or the phone stops seeing it), "
                      "R = its total minutes - update_landmark_min, lambda = the value computed at that landmark; "
                      "exposure += (R / lambda)^rho; n_events += 1 if it was seen to end, else 0",
        },
        "prediction": "z = (x - mean) / std after fill for numeric; lambda = exp(intercept + sum(coef * z)); "
                      "rho = exp(rho_log); theta = (prior_shape + n_events) / (prior_shape + exposure); "
                      "r_q = lambda * (-ln(1 - q) / theta)^(1/rho)",
    }


def synthetic_cases(scaler: dict, lambda_coef: dict, rho_log: float, prior_shape: float,
                    n: int = N_CASES) -> list[dict]:
    num, binary = feature_names()
    _, cats, default_cat = load_categories()
    rng = np.random.default_rng(SEED)
    raw = pd.DataFrame({c: rng.normal(scaler["mean"][c], scaler["std"][c], n) for c in num})
    raw["log_elapsed_min"] = np.log(rng.choice(LANDMARKS_MIN, n))
    hour = rng.uniform(0, 24, n)
    raw["hour_sin"], raw["hour_cos"] = np.sin(2 * np.pi * hour / 24), np.cos(2 * np.pi * hour / 24)
    for c in HISTORY:
        raw.loc[rng.random(n) < 0.1, c] = np.nan
    raw["is_weekend"] = rng.integers(0, 2, n)
    category = rng.choice(cats + [default_cat], n)
    for c in cats:
        raw[f"cat_{c}"] = (category == c).astype(int)

    # Personal state: a third of the cases are new users (theta = 1), the rest have some history.
    n_events = np.where(rng.random(n) < 1 / 3, 0, rng.integers(1, 60, n)).astype(float)
    expo = n_events * rng.lognormal(0, 0.7, n)
    th = personal.theta(prior_shape, n_events, expo)
    q = personal.quantiles(weibull_lambda(lambda_coef, transform(raw, scaler)), np.exp(rho_log), th, ev.QUANTILES)
    cases = []
    for i in range(n):
        x = {c: (None if pd.isna(raw.at[i, c]) else float(raw.at[i, c])) for c in num}
        x |= {"is_weekend": int(raw.at[i, "is_weekend"]), "category": str(category[i])}
        state = {"n_events": float(n_events[i]), "exposure": float(expo[i])}
        cases.append({"input": x, "personal": state, "expected": dict(zip(["q25", "q50", "q75"], map(float, q[i])))})
    return cases


def main() -> None:
    s = build_sessions(load_events(DATA))
    L = build_snapshots(s)
    scaler = fit_scaler(L)
    X = transform(L, scaler)
    lambda_coef, rho_log = weibull_params(fit_weibull(X, L))
    _, binary = feature_names()
    lambda_coef = {k: lambda_coef.get(k, 0.0) for k in ["Intercept"] + list(scaler["mean"]) + binary}
    prior_shape = personal.fit_prior_shape(personal.update_rows(L, weibull_lambda(lambda_coef, X), np.exp(rho_log)))

    params = build_params(scaler, lambda_coef, rho_log, prior_shape)
    cases = synthetic_cases(scaler, lambda_coef, rho_log, prior_shape)
    (ROOT / "params").mkdir(exist_ok=True)
    (ROOT / "parity").mkdir(exist_ok=True)
    (ROOT / "params" / "model_a.json").write_text(json.dumps(params, indent=2, ensure_ascii=False), encoding="utf-8")
    (ROOT / "parity" / "model_a_cases.json").write_text(
        json.dumps({"schema_version": 1, "model": "model_a", "rel_tol": 1e-6, "quantiles": list(ev.QUANTILES),
                    "cases": cases}, indent=2), encoding="utf-8")
    print(f"params/model_a.json: {len(lambda_coef)} coefficients, rho = {np.exp(rho_log):.3f}, "
          f"frailty prior shape = {prior_shape:.3f}")
    print(f"parity/model_a_cases.json: {len(cases)} synthetic cases")


if __name__ == "__main__":
    main()
