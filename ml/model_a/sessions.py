"""Rebuild app sessions from LSApp events with the DECIDED rules in the context doc.

Rules (see "Session reconstruction rules"):
1. Remove only consecutive exact duplicate rows.
2. Pair events per (session_id, app_name): an Opened with no open session starts one,
   an Opened while open is ignored, the next Closed ends it.
3. Unmatched sessions are kept as right-censored at the last time the app is known
   to be in the foreground. Broken is not treated as automatically censored.
4. Merge re-entries into the same app by the same user within 30 s.
5. Timestamps are UTC; shift by -5 h for time-of-day features.
"""

from __future__ import annotations

import tarfile
from pathlib import Path

import numpy as np
import pandas as pd

COLUMNS = ["user_id", "session_id", "timestamp", "app_name", "event_type"]
MERGE_GAP_S = 30
UTC_OFFSET_H = -5


def load_events(path: str | Path) -> pd.DataFrame:
    """Read LSApp events; the released lsapp.tsv.gz is a tar archive holding lsapp.tsv."""
    path = Path(path)
    if path.suffix == ".gz" and tarfile.is_tarfile(path):
        with tarfile.open(path, "r:gz") as tar:
            member = next(m for m in tar.getmembers() if m.name.endswith(".tsv"))
            raw = pd.read_csv(tar.extractfile(member), sep="\t")
    else:
        raw = pd.read_csv(path, sep="\t")
    raw = raw[COLUMNS].copy()
    raw["timestamp"] = pd.to_datetime(raw["timestamp"], format="%Y-%m-%d %H:%M:%S")
    return raw


def drop_consecutive_duplicates(events: pd.DataFrame) -> pd.DataFrame:
    """Rule 1: drop a row only if it is identical to the row directly before it."""
    same_as_prev = (events[COLUMNS] == events[COLUMNS].shift()).all(axis=1)
    return events[~same_as_prev].reset_index(drop=True)


def pair_events(events: pd.DataFrame) -> pd.DataFrame:
    """Rules 2-3: one row per raw app session with start, end and a censored flag."""
    keys = ["user_id", "session_id", "app_name"]
    ev = events.sort_values(keys + ["timestamp"], kind="stable").reset_index(drop=True)
    group = ev.groupby(keys, sort=False).ngroup().to_numpy()
    ts = ev["timestamp"].to_numpy()
    etype = ev["event_type"].to_numpy()

    idx, starts, ends, censored = [], [], [], []
    is_open, open_i, last_ts = False, 0, None
    for i in range(len(ev)):
        if i > 0 and group[i] != group[i - 1] and is_open:
            idx.append(open_i); starts.append(ts[open_i]); ends.append(last_ts); censored.append(True)
            is_open = False
        e = etype[i]
        if e == "Opened":
            if not is_open:
                is_open, open_i = True, i
            last_ts = ts[i]
        elif e == "Closed":
            if is_open:
                idx.append(open_i); starts.append(ts[open_i]); ends.append(ts[i]); censored.append(False)
                is_open = False
        elif is_open:
            last_ts = ts[i]
    if is_open:
        idx.append(open_i); starts.append(ts[open_i]); ends.append(last_ts); censored.append(True)

    out = ev.loc[idx, keys].reset_index(drop=True)
    out["start"] = starts
    out["end"] = ends
    out["censored"] = censored
    return out


def merge_reentries(sessions: pd.DataFrame, gap_s: int = MERGE_GAP_S) -> pd.DataFrame:
    """Rule 4: join sessions of the same user and app that restart within gap_s seconds."""
    s = sessions.sort_values(["user_id", "app_name", "start", "end"], kind="stable").reset_index(drop=True)
    g = s.groupby(["user_id", "app_name"], sort=False)
    prev_end = g["end"].cummax().groupby([s.user_id, s.app_name]).shift()
    new_block = prev_end.isna() | ((s.start - prev_end).dt.total_seconds() > gap_s)
    s["block"] = new_block.cumsum()
    last = s.loc[s.groupby("block")["end"].idxmax()].set_index("block")
    merged = s.groupby("block").agg(user_id=("user_id", "first"), session_id=("session_id", "first"),
                                    app_name=("app_name", "first"), start=("start", "min"),
                                    end=("end", "max"), n_parts=("start", "size"))
    merged["censored"] = last["censored"]
    return merged.reset_index(drop=True)


def build_sessions(events: pd.DataFrame, utc_offset_h: float = UTC_OFFSET_H) -> pd.DataFrame:
    """All rules in order; one row per app session, sorted by user and start.

    utc_offset_h = 0 gives the unshifted-time sensitivity check (LSApp has no documented time zone).
    """
    s = merge_reentries(pair_events(drop_consecutive_duplicates(events)))
    s["duration_s"] = (s.end - s.start).dt.total_seconds()
    s["duration_min"] = s.duration_s / 60
    s["event"] = (~s.censored).astype(int)
    s["local_start"] = s.start + pd.Timedelta(hours=utc_offset_h)
    return s.sort_values(["user_id", "start"], kind="stable").reset_index(drop=True)


if __name__ == "__main__":
    events = load_events("data/lsapp/lsapp.tsv.gz")
    print("raw rows:", len(events), "| users:", events.user_id.nunique(), "| apps:", events.app_name.nunique())
    dedup = drop_consecutive_duplicates(events)
    print(f"after consecutive-duplicate removal: {len(dedup)} ({100 * (1 - len(dedup) / len(events)):.1f}% removed)")
    raw_s = pair_events(dedup)
    print(f"raw sessions: {len(raw_s)} | closed: {100 * (~raw_s.censored).mean():.1f}%"
          f" | zero-second: {100 * (raw_s.end == raw_s.start).mean():.1f}%")
    s = build_sessions(events)
    print(f"merged sessions: {len(s)} | median: {s.duration_s.median():.0f} s"
          f" | zero-second: {100 * (s.duration_s == 0).mean():.1f}% | censored: {100 * s.censored.mean():.2f}%")
    for t in [5, 15, 30]:
        reach = s[s.duration_min > t]
        r = reach.duration_min - t
        print(f"reach {t:>2} min: {len(reach):>5} | median remaining {r.median():.1f} | Q1-Q3 {r.quantile(.25):.1f}-{r.quantile(.75):.1f}")
