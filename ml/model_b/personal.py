"""Model B on the phone: how much sleep a later bedtime costs this person, learned from their own nights.

Within one person, asleep_minutes = a_i + b_i * x + e with x = bedtime / 30 min, e ~ N(0, sigma^2), and the
personal slope b_i ~ N(beta_g, tau_g^2), g = the person's wake-regularity group. The phone keeps five running
sums of its own nights; centring them removes a_i, so the closed-form normal-normal posterior is

    Sxx = sum_xx - sum_x^2 / n,   Sxy = sum_xy - sum_x * sum_y / n
    precision = 1 / tau^2 + Sxx / sigma^2
    mean      = (beta / tau^2 + Sxy / sigma^2) / precision,   sd = precision^-1/2

With no nights the slope is the group prior. Kotlin mirrors these functions exactly (parity cases).
"""

from __future__ import annotations

from dataclasses import dataclass

import numpy as np

UNIT_MIN = 30.0  # x is bedtime in units of 30 minutes
Z50 = 0.6744897501960817  # half-width of a central 50% normal interval, in SDs


@dataclass(frozen=True)
class NightSums:
    n: float = 0.0
    sum_x: float = 0.0
    sum_y: float = 0.0
    sum_xx: float = 0.0
    sum_xy: float = 0.0

    def add(self, bed_min: float, asleep_min: float) -> "NightSums":
        x = bed_min / UNIT_MIN
        return NightSums(self.n + 1, self.sum_x + x, self.sum_y + asleep_min, self.sum_xx + x * x,
                         self.sum_xy + x * asleep_min)


def centred(s: NightSums) -> tuple[float, float]:
    if s.n < 2:
        return 0.0, 0.0
    sxx = max(s.sum_xx - s.sum_x ** 2 / s.n, 0.0)
    sxy = s.sum_xy - s.sum_x * s.sum_y / s.n
    return sxx, sxy


def slope_posterior(s: NightSums, beta: float, tau: float, sigma: float) -> tuple[float, float]:
    """Posterior mean and SD of the personal slope, in asleep minutes per 30 min later bedtime."""
    sxx, sxy = centred(s)
    precision = 1 / tau ** 2 + sxx / sigma ** 2
    mean = (beta / tau ** 2 + sxy / sigma ** 2) / precision
    return float(mean), float(precision ** -0.5)


def sleep_cost(delay_low_min: float, delay_high_min: float, mean: float, sd: float) -> tuple[float, float]:
    """Minutes of sleep a bedtime delay in [low, high] may cost: the low end pairs the short delay with a
    flatter slope (mean + Z50 * sd), the high end the long delay with a steeper one. Never below 0."""
    flat, steep = min(mean + Z50 * sd, 0.0), min(mean - Z50 * sd, 0.0)
    low = -flat * max(delay_low_min, 0.0) / UNIT_MIN
    high = -steep * max(delay_high_min, 0.0) / UNIT_MIN
    return float(low), float(high)


def online_slopes(nights, beta: dict, tau: dict, sigma: dict) -> np.ndarray:
    """Posterior mean slope for each night from that person's earlier nights only (rows sorted by pid, date)."""
    out = np.empty(len(nights))
    for _, idx in nights.groupby("pid", sort=False).indices.items():
        g = nights.iloc[idx]
        grp = g.group.iloc[0]
        s = NightSums()
        for k, (b, a) in enumerate(zip(g.bed.to_numpy(), g.asleep.to_numpy())):
            out[idx[k]] = slope_posterior(s, beta[grp], tau[grp], sigma[grp])[0]
            s = s.add(b, a)
    return out
