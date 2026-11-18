"""Train and evaluate Model A: baselines, Weibull AFT (ships) and XGBoost AFT (benchmark).

Run from the repo root:  python -m ml.model_a.train [--exclude-rewards]
"""

from __future__ import annotations

import argparse

import numpy as np
import pandas as pd
import xgboost as xgb
from lifelines import WeibullAFTFitter
from scipy.stats import norm
from sklearn.model_selection import GroupShuffleSplit

from ml.model_a import evaluate as ev
from ml.model_a import personal
from ml.model_a.features import HISTORY, build_snapshots, feature_names
from ml.model_a.sessions import UTC_OFFSET_H, build_sessions, load_events

SEED = 42
DATA = "data/lsapp/lsapp.tsv.gz"
PENALIZER = 0.001
XGB_PARAMS = dict(objective="survival:aft", eval_metric="aft-nloglik", aft_loss_distribution="normal",
                  aft_loss_distribution_scale=1.2, eta=0.05, max_depth=3, min_child_weight=20,
                  subsample=0.8, colsample_bytree=0.8, seed=SEED)


def fit_scaler(tr: pd.DataFrame) -> dict:
    num, _ = feature_names()
    fill = {c: float(tr[c].mean()) for c in HISTORY}
    filled = tr[num].fillna(fill)
    return {"fill": fill, "mean": filled.mean().to_dict(), "std": filled.std().replace(0, 1).to_dict()}


def transform(d: pd.DataFrame, scaler: dict) -> pd.DataFrame:
    num, binary = feature_names()
    x = d[num].fillna(scaler["fill"])
    x = (x - pd.Series(scaler["mean"])) / pd.Series(scaler["std"])
    return pd.concat([x, d[binary]], axis=1)


def fit_weibull(X: pd.DataFrame, d: pd.DataFrame) -> WeibullAFTFitter:
    X = X.loc[:, X.nunique() > 1]  # e.g. cat_rewards when reward apps are excluded
    return WeibullAFTFitter(penalizer=PENALIZER).fit(X.assign(R=d.R.values, event=d.event.values), "R", "event")


def weibull_lambda(lambda_coef: dict, X: pd.DataFrame) -> np.ndarray:
    return np.exp(lambda_coef["Intercept"] + sum(X[c].to_numpy() * b for c, b in lambda_coef.items() if c != "Intercept"))


def weibull_quantiles(lambda_coef: dict, rho_log: float, X: pd.DataFrame, qs=ev.QUANTILES) -> np.ndarray:
    """r_q = lambda * (-ln(1 - q))^(1/rho); the same formula Kotlin uses."""
    lam, rho = weibull_lambda(lambda_coef, X), np.exp(rho_log)
    return np.column_stack([lam * (-np.log(1 - q)) ** (1 / rho) for q in qs])


def personal_weibull_quantiles(lambda_coef: dict, rho_log: float, tr: pd.DataFrame, Xtr: pd.DataFrame,
                               te: pd.DataFrame, Xte: pd.DataFrame) -> tuple[np.ndarray, float]:
    """Weibull AFT with the gamma-frailty offset, updated online from each user's earlier sessions."""
    rho = np.exp(rho_log)
    lam_tr, lam_te = weibull_lambda(lambda_coef, Xtr), weibull_lambda(lambda_coef, Xte)
    a = personal.fit_prior_shape(personal.update_rows(tr, lam_tr, rho))
    pool = pd.concat([personal.update_rows(tr, lam_tr, rho), personal.update_rows(te, lam_te, rho)])
    n_ev, expo = personal.online_state(te, pool)
    return personal.quantiles(lam_te, rho, personal.theta(a, n_ev, expo), ev.QUANTILES), a


def weibull_params(m: WeibullAFTFitter) -> tuple[dict, float]:
    return m.params_.loc["lambda_"].to_dict(), float(m.params_.loc[("rho_", "Intercept")])


def fit_xgb(X: pd.DataFrame, d: pd.DataFrame) -> xgb.Booster:
    def dm(Xp, dp):
        m = xgb.DMatrix(Xp.to_numpy(), feature_names=list(Xp.columns))
        m.set_float_info("label_lower_bound", dp.R.to_numpy())
        m.set_float_info("label_upper_bound", np.where(dp.event == 1, dp.R, np.inf))
        return m
    itr, iva = next(GroupShuffleSplit(n_splits=1, test_size=0.2, random_state=SEED).split(X, groups=d.user_id))
    return xgb.train(XGB_PARAMS, dm(X.iloc[itr], d.iloc[itr]), 2000, evals=[(dm(X.iloc[iva], d.iloc[iva]), "va")],
                     early_stopping_rounds=50, verbose_eval=False)


def xgb_quantiles(b: xgb.Booster, X: pd.DataFrame, qs=ev.QUANTILES) -> np.ndarray:
    mu = b.predict(xgb.DMatrix(X.to_numpy(), feature_names=list(X.columns)), output_margin=True,
                   iteration_range=(0, b.best_iteration + 1))
    return np.column_stack([np.exp(mu + XGB_PARAMS["aft_loss_distribution_scale"] * norm.ppf(q)) for q in qs])


def run_split(name: str, s_tr: pd.DataFrame, tr: pd.DataFrame, te: pd.DataFrame) -> tuple[list[dict], dict]:
    scaler = fit_scaler(tr)
    Xtr, Xte = transform(tr, scaler), transform(te, scaler)
    wb = weibull_params(fit_weibull(Xtr, tr))
    wb_personal, a = personal_weibull_quantiles(*wb, tr, Xtr, te, Xte)
    print(f"{name}: frailty prior shape a = {a:.2f} (variance {1 / a:.3f})")
    preds = {
        "Baseline: personal median length": ev.baseline_personal_length(s_tr, te),
        "Baseline: personal remaining": ev.baseline_personal_remaining(tr, te),
        "Weibull AFT": weibull_quantiles(*wb, Xte),
        "Weibull AFT + personal offset": wb_personal,
        "XGBoost AFT": xgb_quantiles(fit_xgb(Xtr, tr), Xte),
    }
    rows = []
    for group, mask in ev.report_groups(te).items():
        for model, q in preds.items():
            rows.append({"split": name, "group": group, "model": model} | ev.metrics(q[mask], te[mask]))
    return rows, preds


SHIPPED = "Weibull AFT + personal offset"
COMPARED = ["Baseline: personal remaining", "Weibull AFT", "XGBoost AFT"]


def bootstrap_rows(split: str, te: pd.DataFrame, preds: dict) -> list[dict]:
    """MAE difference of the shipped model against each alternative, with a user-cluster 95% interval."""
    rows = []
    for group in ("t=5", "all landmarks"):
        mask = ev.report_groups(te)[group]
        for other in COMPARED:
            d, lo, hi = ev.bootstrap_mae_diff(preds[SHIPPED][mask], preds[other][mask], te[mask])
            rows.append({"split": split, "group": group, "vs": other, "mae_diff": d, "ci_lo": lo, "ci_hi": hi})
    return rows


def evaluate_all(s: pd.DataFrame, L: pd.DataFrame) -> tuple[pd.DataFrame, pd.DataFrame]:
    """Metric table (chronological and 5-fold user-held-out mean) and bootstrap MAE differences."""
    s_tr = s[ev.chronological_split(s)]
    in_tr = L.sid.isin(s_tr.sid).to_numpy()
    rows, preds = run_split("chronological 80/20", s_tr, L[in_tr], L[~in_tr])
    boot = bootstrap_rows("chronological 80/20", L[~in_tr], preds)

    # Every user is in exactly one test fold, so the fold predictions pool into one user-held-out test set.
    fold_te, fold_preds = [], []
    for k, (itr, ite) in enumerate(ev.user_folds(L)):
        users = L.user_id.iloc[itr].unique()
        r, p = run_split(f"user fold {k}", s[s.user_id.isin(users)], L.iloc[itr], L.iloc[ite])
        rows += r
        fold_te.append(L.iloc[ite])
        fold_preds.append(p)
    pooled = {m: np.vstack([p[m] for p in fold_preds]) for m in fold_preds[0]}
    boot += bootstrap_rows("user-held-out (pooled folds)", pd.concat(fold_te), pooled)

    res = pd.DataFrame(rows)
    res["split"] = np.where(res.split.str.startswith("user fold"), "user-held-out (5-fold mean)", res.split)
    table = res.groupby(["split", "group", "model"], sort=False).mean(numeric_only=True)
    return table, pd.DataFrame(boot)


def main(exclude_rewards: bool = False, utc_offset_h: float = UTC_OFFSET_H) -> None:
    s = build_sessions(load_events(DATA), utc_offset_h)
    s["sid"] = np.arange(len(s))
    L = build_snapshots(s)
    if exclude_rewards:
        L = L[L.category != "rewards"].reset_index(drop=True)
    print(f"sessions: {len(s)} | snapshots: {len(L)} | censored snapshots: {100 * (1 - L.event.mean()):.1f}%")
    print(L.t.value_counts().sort_index().to_string(), "\n")

    table, boot = evaluate_all(s, L)
    pd.set_option("display.width", 160)
    print(table.round(3).to_string())
    print(f"\nMAE({SHIPPED}) - MAE(other), minutes, user-cluster bootstrap 95% interval:")
    print(boot.round(3).to_string(index=False))


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--exclude-rewards", action="store_true")
    p.add_argument("--utc-offset", type=float, default=UTC_OFFSET_H,
                   help="hours added to LSApp timestamps for time-of-day features; 0 = unshifted sensitivity check")
    args = p.parse_args()
    main(args.exclude_rewards, args.utc_offset)
