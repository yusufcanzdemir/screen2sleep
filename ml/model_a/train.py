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
from ml.model_a.features import HISTORY, build_snapshots, feature_names
from ml.model_a.sessions import build_sessions, load_events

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


def weibull_quantiles(lambda_coef: dict, rho_log: float, X: pd.DataFrame, qs=ev.QUANTILES) -> np.ndarray:
    """r_q = lambda * (-ln(1 - q))^(1/rho); the same formula Kotlin uses."""
    lin = lambda_coef["Intercept"] + sum(X[c].to_numpy() * b for c, b in lambda_coef.items() if c != "Intercept")
    lam, rho = np.exp(lin), np.exp(rho_log)
    return np.column_stack([lam * (-np.log(1 - q)) ** (1 / rho) for q in qs])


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


def run_split(name: str, s_tr: pd.DataFrame, tr: pd.DataFrame, te: pd.DataFrame) -> list[dict]:
    scaler = fit_scaler(tr)
    Xtr, Xte = transform(tr, scaler), transform(te, scaler)
    wb = weibull_params(fit_weibull(Xtr, tr))
    preds = {
        "Baseline: personal median length": ev.baseline_personal_length(s_tr, te),
        "Baseline: personal remaining": ev.baseline_personal_remaining(tr, te),
        "Weibull AFT": weibull_quantiles(*wb, Xte),
        "XGBoost AFT": xgb_quantiles(fit_xgb(Xtr, tr), Xte),
    }
    rows = []
    for group, mask in ev.report_groups(te).items():
        for model, q in preds.items():
            rows.append({"split": name, "group": group, "model": model} | ev.metrics(q[mask], te[mask]))
    return rows


def main(exclude_rewards: bool = False) -> None:
    s = build_sessions(load_events(DATA))
    s["sid"] = np.arange(len(s))
    L = build_snapshots(s)
    if exclude_rewards:
        L = L[L.category != "rewards"].reset_index(drop=True)
    print(f"sessions: {len(s)} | snapshots: {len(L)} | censored snapshots: {100 * (1 - L.event.mean()):.1f}%")
    print(L.t.value_counts().sort_index().to_string(), "\n")

    rows = []
    s_tr = s[ev.chronological_split(s)]
    in_tr = L.sid.isin(s_tr.sid).to_numpy()
    rows += run_split("chronological 80/20", s_tr, L[in_tr], L[~in_tr])

    for k, (itr, ite) in enumerate(ev.user_folds(L)):
        users = L.user_id.iloc[itr].unique()
        rows += run_split(f"user fold {k}", s[s.user_id.isin(users)], L.iloc[itr], L.iloc[ite])

    res = pd.DataFrame(rows)
    res["split"] = np.where(res.split.str.startswith("user fold"), "user-held-out (5-fold mean)", res.split)
    table = res.groupby(["split", "group", "model"], sort=False).mean(numeric_only=True)
    pd.set_option("display.width", 160)
    print(table.round(3).to_string())


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--exclude-rewards", action="store_true")
    main(p.parse_args().exclude_rewards)
