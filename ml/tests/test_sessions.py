import pandas as pd

from ml.model_a.sessions import build_sessions, drop_consecutive_duplicates, merge_reentries, pair_events


def events(rows):
    df = pd.DataFrame(rows, columns=["user_id", "session_id", "timestamp", "app_name", "event_type"])
    df["timestamp"] = pd.to_datetime(df.timestamp)
    return df


def test_only_consecutive_duplicates_are_removed():
    df = events([
        (1, 1, "2018-01-01 10:00:00", "A", "Opened"),
        (1, 1, "2018-01-01 10:00:00", "A", "Opened"),
        (1, 1, "2018-01-01 10:00:05", "A", "Closed"),
        (1, 1, "2018-01-01 10:00:00", "A", "Opened"),
    ])
    assert len(drop_consecutive_duplicates(df)) == 3


def test_pairing_ignores_repeated_opened_and_orphan_closed():
    df = events([
        (1, 1, "2018-01-01 10:00:00", "A", "Closed"),
        (1, 1, "2018-01-01 10:00:10", "A", "Opened"),
        (1, 1, "2018-01-01 10:00:20", "A", "Opened"),
        (1, 1, "2018-01-01 10:01:10", "A", "Closed"),
    ])
    s = pair_events(df)
    assert len(s) == 1
    assert s.start[0] == pd.Timestamp("2018-01-01 10:00:10")
    assert s.end[0] == pd.Timestamp("2018-01-01 10:01:10")
    assert not s.censored[0]


def test_unmatched_session_is_censored_at_last_known_event():
    df = events([
        (1, 1, "2018-01-01 10:00:00", "A", "Opened"),
        (1, 1, "2018-01-01 10:02:00", "A", "User Interaction"),
        (1, 1, "2018-01-01 10:03:00", "A", "Broken"),
    ])
    s = pair_events(df)
    assert s.censored[0]
    assert s.end[0] == pd.Timestamp("2018-01-01 10:03:00")


def test_broken_does_not_end_or_censor_a_closed_session():
    df = events([
        (1, 1, "2018-01-01 10:00:00", "A", "Opened"),
        (1, 1, "2018-01-01 10:01:00", "A", "Broken"),
        (1, 1, "2018-01-01 10:04:00", "A", "Closed"),
    ])
    s = pair_events(df)
    assert not s.censored[0]
    assert (s.end[0] - s.start[0]).total_seconds() == 240


def test_reentry_within_30s_merges_across_phone_sessions():
    df = events([
        (1, 1, "2018-01-01 10:00:00", "A", "Opened"),
        (1, 1, "2018-01-01 10:01:00", "A", "Closed"),
        (1, 2, "2018-01-01 10:01:30", "A", "Opened"),
        (1, 2, "2018-01-01 10:03:00", "A", "Closed"),
        (1, 2, "2018-01-01 10:03:31", "A", "Opened"),
        (1, 2, "2018-01-01 10:04:00", "A", "Closed"),
    ])
    s = merge_reentries(pair_events(df))
    assert list(s.n_parts) == [2, 1]
    assert (s.end[0] - s.start[0]).total_seconds() == 180


def test_merge_keeps_users_and_apps_apart():
    df = events([
        (1, 1, "2018-01-01 10:00:00", "A", "Opened"),
        (1, 1, "2018-01-01 10:01:00", "A", "Closed"),
        (1, 1, "2018-01-01 10:01:05", "B", "Opened"),
        (1, 1, "2018-01-01 10:02:00", "B", "Closed"),
        (2, 9, "2018-01-01 10:01:10", "A", "Opened"),
        (2, 9, "2018-01-01 10:02:00", "A", "Closed"),
    ])
    s = build_sessions(df)
    assert len(s) == 3
    assert s.local_start[0] == pd.Timestamp("2018-01-01 05:00:00")
