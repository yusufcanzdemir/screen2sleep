"""GLOBEM loading and night alignment for Model B. Aggregates only: nothing here prints rows, pids or dates.

GLOBEM stays on the credentialed machine. Point GLOBEM_DIR at the folder that holds INS-W_1 ... INS-W_4.

Night alignment (checked 2026-11-18 on all four cohorts): one main sleep episode, "night D", is
    firstbedtime of row D   minutes after D 00:00, so 1518 = 01:18 on D+1
    sumduration* of row D   asleep / awake / in bed during that episode
    lastwaketime of row D+1 minutes after D+1 00:00
bed(D), wake(D+1) + 1440 and inbed(D) agree within 5 min on 56% of nights; bed and wake of the same row
agree on 4%, so pairing them from one row shifts the wake time by a night.
"""

from __future__ import annotations

import os
from pathlib import Path

import numpy as np
import pandas as pd

ROOT = Path(__file__).resolve().parents[2]
GLOBEM_DIR = Path(os.environ.get("GLOBEM_DIR", ROOT / "data" / "globem"))
COHORTS = ["INS-W_1", "INS-W_2", "INS-W_3", "INS-W_4"]
DISCOVERY = {"INS-W_1", "INS-W_2"}

SLEEP = "f_slp:fitbit_sleep_summary_rapids_"
SLEEP_COLS = {
    "bed": SLEEP + "firstbedtimemain:allday",
    "wake": SLEEP + "lastwaketimemain:allday",
    "asleep": SLEEP + "sumdurationasleepmain:allday",
}
MIN_ASLEEP, MAX_ASLEEP = 120, 900  # minutes; outside this a record is a nap or a broken night
MIN_NIGHTS = 14  # nights a person needs before they enter the model


def load_sleep(root: Path = GLOBEM_DIR) -> pd.DataFrame:
    frames = []
    for cohort in COHORTS:
        path = root / cohort / "FeatureData" / "sleep.csv"
        if not path.exists():
            raise FileNotFoundError(f"{path} not found; set GLOBEM_DIR to the folder holding {cohort}")
        df = pd.read_csv(path, usecols=["pid", "date", *SLEEP_COLS.values()])
        df = df.rename(columns={v: k for k, v in SLEEP_COLS.items()})
        df["date"] = pd.to_datetime(df["date"])
        df["cohort"] = cohort
        frames.append(df)
    return pd.concat(frames, ignore_index=True)


def build_nights(rows: pd.DataFrame) -> pd.DataFrame:
    """One row per night D: bed and asleep from row D, wake from row D+1 (all minutes after D 00:00)."""
    n = rows[["pid", "date", "cohort", "bed", "asleep"]].copy()
    nxt = rows[["pid", "date", "wake"]].copy()
    nxt["date"] -= pd.Timedelta(days=1)
    n = n.merge(nxt, on=["pid", "date"], how="left")
    n["wake"] = n.wake + 1440
    n["next_weekday"] = (n.date + pd.Timedelta(days=1)).dt.dayofweek.lt(5).astype(int)
    ok = n.asleep.between(MIN_ASLEEP, MAX_ASLEEP) & n.bed.notna()
    n = n[ok].sort_values(["pid", "date"]).reset_index(drop=True)
    return n[n.groupby("pid").bed.transform("size") >= MIN_NIGHTS].reset_index(drop=True)


def wake_regularity(nights: pd.DataFrame) -> pd.Series:
    """Per person: SD of wake time (minutes) over nights followed by a weekday."""
    wk = nights[(nights.next_weekday == 1) & nights.wake.notna()]
    return wk.groupby("pid").wake.std()


def assign_groups(nights: pd.DataFrame, cut_points: list[float], names: list[str]) -> pd.Series:
    sd = nights.pid.map(wake_regularity(nights))
    return pd.cut(sd, [-np.inf, *cut_points, np.inf], labels=names).astype(str)
