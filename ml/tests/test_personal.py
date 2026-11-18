import numpy as np
import pandas as pd

from ml.model_a import personal


def test_no_history_gives_population_quantiles():
    th = personal.theta(2.0, np.zeros(3), np.zeros(3))
    q = personal.quantiles(np.array([1.0, 2.0, 4.0]), 0.9, th, [0.5])
    assert np.allclose(th, 1)
    assert np.allclose(q[:, 0], np.array([1.0, 2.0, 4.0]) * np.log(2) ** (1 / 0.9))


def test_longer_sessions_than_expected_lower_theta_and_lengthen_prediction():
    # Five completed sessions, each twice as long as the model's lambda (rho = 1 -> exposure 2 each).
    th = personal.theta(2.0, np.array([5.0]), np.array([10.0]))
    assert th[0] < 1
    assert personal.quantiles(np.array([3.0]), 1.0, th, [0.5])[0, 0] > 3.0 * np.log(2)


def test_censored_sessions_only_add_exposure():
    th_closed = personal.theta(2.0, np.array([1.0]), np.array([1.0]))
    th_censored = personal.theta(2.0, np.array([0.0]), np.array([1.0]))
    assert th_censored[0] < th_closed[0]


def test_online_state_uses_only_sessions_over_before_the_prediction_moment():
    t0 = pd.Timestamp("2018-01-01 22:00")
    u = pd.DataFrame({"user_id": [1, 1, 2], "end": [t0, t0 + pd.Timedelta(minutes=30), t0],
                      "d": [1, 1, 1], "e": [0.5, 2.0, 9.0]})
    L = pd.DataFrame({"user_id": [1, 1], "t": [5, 5],
                      "start": [t0 - pd.Timedelta(minutes=5), t0 + pd.Timedelta(minutes=20)]})
    n_ev, expo = personal.online_state(L, u)
    # First row: prediction moment equals the first end, which is not yet counted (strictly before).
    assert list(n_ev) == [0, 1]
    assert list(expo) == [0, 0.5]


def test_prior_shape_grows_when_users_do_not_differ():
    rng = np.random.default_rng(0)
    same = pd.DataFrame({"user_id": np.repeat(np.arange(200), 20), "d": 1, "e": rng.exponential(1, 4000)})
    theta_u = np.repeat(rng.gamma(2, 1 / 2, 200), 20)
    differ = same.assign(e=rng.exponential(1, 4000) / theta_u)
    assert personal.fit_prior_shape(same) > 20
    assert 1 < personal.fit_prior_shape(differ) < 4
