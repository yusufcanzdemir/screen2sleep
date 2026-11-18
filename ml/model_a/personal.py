"""Personal offset for Model A: a gamma frailty on top of the population Weibull AFT.

Each user gets a multiplier theta on the Weibull hazard, S(r) = exp(-theta * (r / lambda)^rho).
With a Gamma(a, a) prior (mean 1) the posterior after the user's own sessions is closed form:

    theta = (a + n_events) / (a + exposure)

where every past session that reached UPDATE_LANDMARK_MIN adds (R / lambda)^rho to exposure and,
if it was seen to end, 1 to n_events. Censored sessions count through their exposure only, so
censoring is handled exactly. The phone keeps just these two numbers per user. With no history
theta = 1 and the prediction equals the population model. theta < 1 means longer sessions than
the model expects, theta > 1 shorter ones.
"""

from __future__ import annotations

import numpy as np
import pandas as pd
from scipy.optimize import minimize_scalar
from scipy.special import gammaln

UPDATE_LANDMARK_MIN = 5


def exposure(R: np.ndarray, lam: np.ndarray, rho: float) -> np.ndarray:
    return (R / lam) ** rho


def update_rows(L: pd.DataFrame, lam: np.ndarray, rho: float) -> pd.DataFrame:
    """One row per session that reached the update landmark, with the time its outcome is known."""
    m = (L.t == UPDATE_LANDMARK_MIN).to_numpy()
    u = L.loc[m, ["user_id", "end"]].copy()
    u["d"] = L.event.to_numpy()[m]
    u["e"] = exposure(L.R.to_numpy()[m], lam[m], rho)
    return u


def fit_prior_shape(u: pd.DataFrame) -> float:
    """Gamma prior shape a (= rate) by maximum marginal likelihood over users; frailty variance is 1/a."""
    per_user = u.groupby("user_id")[["d", "e"]].sum()
    D, E = per_user.d.to_numpy(), per_user.e.to_numpy()

    def nll(log_a: float) -> float:
        a = np.exp(log_a)
        return -np.sum(gammaln(a + D) - gammaln(a) + a * np.log(a) - (a + D) * np.log(a + E))

    return float(np.exp(minimize_scalar(nll, bounds=(-5, 10), method="bounded").x))


def online_state(L: pd.DataFrame, u: pd.DataFrame) -> tuple[np.ndarray, np.ndarray]:
    """n_events and exposure from the user's sessions that ended before each row's prediction moment."""
    moment = (L.start + pd.to_timedelta(L.t, unit="m")).to_numpy()
    n_ev, expo = np.zeros(len(L)), np.zeros(len(L))
    by_user = {k: g.sort_values("end") for k, g in u.groupby("user_id")}
    for user, idx in L.groupby("user_id").indices.items():
        g = by_user.get(user)
        if g is None:
            continue
        k = np.searchsorted(g.end.to_numpy(), moment[idx], side="left")
        cd, ce = np.concatenate([[0], g.d.cumsum()]), np.concatenate([[0], g.e.cumsum()])
        n_ev[idx], expo[idx] = cd[k], ce[k]
    return n_ev, expo


def theta(a: float, n_events: np.ndarray, expo: np.ndarray) -> np.ndarray:
    return (a + n_events) / (a + expo)


def quantiles(lam: np.ndarray, rho: float, th: np.ndarray, qs) -> np.ndarray:
    """r_q = lambda * (-ln(1 - q) / theta)^(1/rho); theta = 1 gives the population quantiles."""
    return np.column_stack([lam * (-np.log(1 - q) / th) ** (1 / rho) for q in qs])
