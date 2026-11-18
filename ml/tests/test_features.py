import numpy as np
import pandas as pd

from ml.model_a.features import add_session_history, build_snapshots

T0 = pd.Timestamp("2018-01-01 20:00")


def sessions(rows):
    """rows: (user_id, app_name, start offset min, duration min, completed)."""
    s = pd.DataFrame(rows, columns=["user_id", "app_name", "start_min", "duration_min", "event"])
    s["start"] = T0 + pd.to_timedelta(s.start_min, unit="m")
    s["end"] = s.start + pd.to_timedelta(s.duration_min, unit="m")
    s["duration_s"] = s.duration_min * 60
    s["censored"] = s.event == 0
    s["local_start"] = s.start
    return s.drop(columns="start_min")


def test_use_today_counts_only_minutes_before_the_session_started():
    # A runs 0-20 min; B starts at 10 while A is still open, so only 10 minutes of A are known.
    h = add_session_history(sessions([(1, "A", 0, 20, 1), (1, "B", 10, 2, 1), (1, "C", 30, 1, 1)]))
    assert list(h.use_today_min) == [0, 10, 22]


def test_landmark_history_ignores_sessions_still_running_at_the_prediction_moment():
    L = build_snapshots(sessions([
        (1, "A", 0, 40, 1),    # still running when B and C reach 5 min
        (1, "B", 1, 10, 1),    # ends at 11, after C's prediction moment (7)
        (1, "C", 2, 6, 1),
        (1, "D", 60, 6, 1),    # by now A and B have ended, C ended at 8
    ]))
    at5 = L[L.t == 5].set_index("app_name").hist_lm_logR
    assert np.isnan(at5["A"]) and np.isnan(at5["B"]) and np.isnan(at5["C"])
    assert at5["D"] == np.mean(np.log([35, 5, 1]))


def test_censored_sessions_do_not_enter_duration_history():
    s = sessions([(1, "A", 0, 10, 0), (1, "A", 20, 8, 1), (1, "A", 40, 7, 1)])
    h = add_session_history(s)
    assert np.isnan(h.hist_app_mean_logD[1])
    assert h.hist_app_mean_logD[2] == np.log1p(8 * 60)
    L = build_snapshots(s)
    assert L[(L.t == 5) & (L.start == s.start[2])].hist_lm_logR.item() == np.log(3)
