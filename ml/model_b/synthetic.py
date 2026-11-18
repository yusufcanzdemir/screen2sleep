"""Synthetic nights with the shape of the GLOBEM night table and known Model B parameters.

Used by the tests to check that train.fit_group recovers beta, tau and sigma, and by anyone without GLOBEM
access. Nothing here is derived from GLOBEM rows.
"""

from __future__ import annotations

import numpy as np
import pandas as pd


def make_nights(n_people: int = 300, n_nights: int = 40, beta: float = -15.0, tau: float = 7.0,
                sigma: float = 60.0, seed: int = 7) -> pd.DataFrame:
    rng = np.random.default_rng(seed)
    rows = []
    for p in range(n_people):
        bed_mean = rng.normal(1500, 60)        # about 01:00
        asleep_mean = rng.normal(430, 40)
        slope = rng.normal(beta, tau)
        start = pd.Timestamp("2019-04-01")
        for d in range(n_nights):
            bed = bed_mean + rng.normal(0, 50)
            asleep = asleep_mean + slope * (bed - bed_mean) / 30 + rng.normal(0, sigma)
            rows.append({"pid": f"p{p}", "date": start + pd.Timedelta(days=d), "cohort": f"INS-W_{1 + p % 4}",
                         "bed": bed, "asleep": asleep, "wake": np.nan,
                         "next_weekday": int((start + pd.Timedelta(days=d + 1)).dayofweek < 5)})
    return pd.DataFrame(rows)
