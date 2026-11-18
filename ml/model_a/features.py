"""Landmark snapshots and features for Model A.

One row per (session, landmark t) for sessions still active at t minutes. The target is
the remaining time R = duration - t in minutes; censored sessions keep event = 0.
Every feature uses only what the phone knows at the prediction moment start + t.
"""

from __future__ import annotations

import json
from pathlib import Path

import numpy as np
import pandas as pd

LANDMARKS_MIN = [5, 10, 15, 20, 30]
CATEGORIES_PATH = Path(__file__).resolve().parents[2] / "shared" / "app_categories.json"
DAY_START_HOUR = 0  # "use so far today" resets at this local hour (OPEN)

NUMERIC = ["log_elapsed_min", "hour_sin", "hour_cos", "log_use_today_min", "log_gap_prev_min",
           "hist_log_n", "hist_app_mean_logD", "hist_lm_logR"]
HISTORY = ["log_gap_prev_min", "hist_app_mean_logD", "hist_lm_logR"]  # may be missing for new users


def load_categories(path: Path = CATEGORIES_PATH) -> tuple[dict[str, str], list[str], str]:
    spec = json.loads(path.read_text(encoding="utf-8"))
    app2cat = {app: cat for cat, apps in spec["categories"].items() for app in apps}
    return app2cat, list(spec["categories"]), spec["default_category"]


def _running_overlap_min(s: pd.DataFrame, day: pd.Series) -> np.ndarray:
    """Minutes of earlier same-day sessions that fall after each session's start, i.e. not yet known then.

    Sessions of different apps can overlap (re-entry merging, censored ends), so an earlier-started
    session may still be running when the next one starts. s must be sorted by user and start.
    """
    keys = [s.user_id, day]
    prev_end = s.groupby(keys).end.cummax().groupby(keys).shift()
    pos = s.groupby(keys).cumcount().to_numpy()
    starts, ends = s.start.to_numpy(), s.end.to_numpy()
    out = np.zeros(len(s))
    for i in np.flatnonzero((prev_end > s.start).to_numpy()):
        over = ends[i - pos[i]:i] - starts[i]
        out[i] = over[over > np.timedelta64(0)].sum() / np.timedelta64(1, "m")
    return out


def add_session_history(s: pd.DataFrame) -> pd.DataFrame:
    """Per-session context known at the session start, from the user's earlier sessions only."""
    s = s.sort_values(["user_id", "start"], kind="stable").reset_index(drop=True)
    s["logD"] = np.log1p(s.duration_s)
    g = s.groupby("user_id")
    s["hist_n"] = g.cumcount()
    prev_end = g["end"].cummax().groupby(s.user_id).shift()
    s["gap_prev_min"] = ((s.start - prev_end).dt.total_seconds() / 60).clip(lower=0)
    # Completed sessions only: a censored duration is a lower bound, not the session's length.
    # Same-app sessions never overlap after re-entry merging, so earlier ones have ended by now.
    s["hist_app_mean_logD"] = s.logD.where(s.event == 1).groupby([s.user_id, s.app_name]).transform(
        lambda x: x.shift().expanding().mean())

    day = (s.local_start - pd.Timedelta(hours=DAY_START_HOUR)).dt.date
    s["use_today_min"] = s.groupby([s.user_id, day]).duration_min.transform(lambda x: x.shift(fill_value=0).cumsum())
    s["use_today_min"] -= _running_overlap_min(s, day)
    return s


def past_landmark_logR(L: pd.DataFrame) -> np.ndarray:
    """Mean ln(R) of the user's earlier completed sessions at the same landmark that ended before the prediction moment.

    Ordered by end time, not start: a session that started earlier but is still running at
    start + t has no known remaining time yet. Censored sessions are left out (R is only a lower bound).
    """
    out = np.full(len(L), np.nan)
    moment = (L.start + pd.to_timedelta(L.t, unit="m")).to_numpy()
    for idx in L.groupby(["user_id", "t"]).indices.values():
        g = L.iloc[idx]
        done = g[g.event == 1].sort_values("end")
        if done.empty:
            continue
        k = np.searchsorted(done.end.to_numpy(), moment[idx], side="left")
        csum = np.concatenate([[0], np.log(done.R.to_numpy()).cumsum()])
        out[idx] = np.where(k > 0, csum[k] / np.maximum(k, 1), np.nan)
    return out


def build_snapshots(s: pd.DataFrame, landmarks: list[int] = LANDMARKS_MIN) -> pd.DataFrame:
    app2cat, cats, default_cat = load_categories()
    s = add_session_history(s)
    parts = []
    for t in landmarks:
        alive = s[s.duration_min > t].copy()
        alive["t"] = t
        alive["R"] = alive.duration_min - t
        parts.append(alive)
    L = pd.concat(parts, ignore_index=True)
    L["hist_lm_logR"] = past_landmark_logR(L)

    moment = L.local_start + pd.to_timedelta(L.t, unit="m")
    hour = moment.dt.hour + moment.dt.minute / 60
    L["local_hour"] = hour
    L["log_elapsed_min"] = np.log(L.t)
    L["hour_sin"] = np.sin(2 * np.pi * hour / 24)
    L["hour_cos"] = np.cos(2 * np.pi * hour / 24)
    L["is_weekend"] = (moment.dt.dayofweek >= 5).astype(int)
    L["log_use_today_min"] = np.log1p(L.use_today_min)
    L["log_gap_prev_min"] = np.log1p(L.gap_prev_min)
    L["hist_log_n"] = np.log1p(L.hist_n)
    L["category"] = L.app_name.map(app2cat).fillna(default_cat)
    for c in cats:
        L[f"cat_{c}"] = (L.category == c).astype(int)
    return L


def feature_names() -> tuple[list[str], list[str]]:
    _, cats, _ = load_categories()
    return NUMERIC, ["is_weekend"] + [f"cat_{c}" for c in cats]
