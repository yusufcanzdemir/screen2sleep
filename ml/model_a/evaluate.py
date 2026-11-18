"""Splits, baselines and metrics for Model A (see "Evaluation" in the context doc)."""

from __future__ import annotations

import numpy as np
import pandas as pd
from lifelines.utils import concordance_index
from sklearn.model_selection import GroupKFold

MIN_HISTORY = 5  # fewer sessions than this -> fall back to the next level
EVENING_HOURS = (21, 1)  # report window, local time
QUANTILES = (0.25, 0.5, 0.75)


def chronological_split(s: pd.DataFrame, train_frac: float = 0.8) -> pd.Series:
    """True for the first train_frac of each user's sessions by start time."""
    rank = s.groupby("user_id").start.rank(method="first")
    n = s.groupby("user_id").start.transform("size")
    return rank <= train_frac * n


def user_folds(L: pd.DataFrame, n_splits: int = 5):
    return list(GroupKFold(n_splits=n_splits).split(L, groups=L.user_id))


def _levels(train: pd.DataFrame, value: str, keys: list[list[str]]) -> list[pd.DataFrame]:
    out = []
    for i, k in enumerate(keys):
        g = train.groupby(k)[value]
        stats = pd.DataFrame({q: g.quantile(q) for q in QUANTILES})
        out.append(stats if i == len(keys) - 1 else stats[g.size() >= MIN_HISTORY])
    return out


def _lookup(test: pd.DataFrame, levels: list[pd.DataFrame], keys: list[list[str]]) -> np.ndarray:
    pred = np.full((len(test), len(QUANTILES)), np.nan)
    for stats, k in zip(levels, keys):
        missing = np.isnan(pred[:, 0])
        hit = test.loc[missing, k].merge(stats, left_on=k, right_index=True, how="left")[list(QUANTILES)].to_numpy()
        pred[missing] = hit
    return pred


def baseline_personal_length(train_sessions: pd.DataFrame, test: pd.DataFrame) -> np.ndarray:
    """max(0, personal median session length - elapsed); person x app -> app -> global."""
    tr = train_sessions.assign(_all=0)
    keys = [["user_id", "app_name"], ["app_name"], ["_all"]]
    levels = _levels(tr, "duration_min", keys)
    med = _lookup(test.assign(_all=0), levels, keys)[:, 1]
    q = np.maximum(0, med - test.t.to_numpy())
    return np.column_stack([q, q, q])


def baseline_personal_remaining(train_L: pd.DataFrame, test: pd.DataFrame) -> np.ndarray:
    """Quartiles of remaining time in the person's past sessions that reached the same t."""
    keys = [["user_id", "t"], ["app_name", "t"], ["t"]]
    return _lookup(test, _levels(train_L, "R", keys), keys)


def metrics(pred_q: np.ndarray, te: pd.DataFrame) -> dict:
    R, E = te.R.to_numpy(), te.event.to_numpy()
    lo, med, hi = pred_q[:, 0], pred_q[:, 1], pred_q[:, 2]
    done = E == 1
    err = np.abs(med[done] - R[done])
    return dict(n=len(te), mae=err.mean(), medae=np.median(err),
                c_index=concordance_index(R, med, E) if done.any() and len(te) > 1 else np.nan,
                coverage=np.mean((R[done] >= lo[done]) & (R[done] <= hi[done])),
                width=np.mean(hi - lo))


def bootstrap_mae_diff(pred_a: np.ndarray, pred_b: np.ndarray, te: pd.DataFrame, n_boot: int = 2000,
                       seed: int = 42) -> tuple[float, float, float]:
    """MAE(a) - MAE(b) on completed sessions with a paired 95% interval, resampling users (not rows)."""
    done = (te.event == 1).to_numpy()
    R = te.R.to_numpy()[done]
    err_a, err_b = np.abs(pred_a[done, 1] - R), np.abs(pred_b[done, 1] - R)
    codes, users = pd.factorize(te.user_id.to_numpy()[done])
    sum_a, sum_b, cnt = np.bincount(codes, err_a), np.bincount(codes, err_b), np.bincount(codes)
    pick = np.random.default_rng(seed).integers(0, len(users), (n_boot, len(users)))
    diffs = (sum_a[pick].sum(1) - sum_b[pick].sum(1)) / cnt[pick].sum(1)
    lo, hi = np.quantile(diffs, [0.025, 0.975])
    return float(err_a.mean() - err_b.mean()), float(lo), float(hi)


def is_evening(te: pd.DataFrame) -> np.ndarray:
    start, end = EVENING_HOURS
    return ((te.local_hour >= start) | (te.local_hour < end)).to_numpy()


def report_groups(te: pd.DataFrame) -> dict[str, np.ndarray]:
    t = te.t.to_numpy()
    return {"t=5": t == 5, "t=15": t == 15, "t=30": t == 30,
            "t=5 evening": (t == 5) & is_evening(te), "all landmarks": np.ones(len(te), bool)}
