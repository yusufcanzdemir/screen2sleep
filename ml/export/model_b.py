"""Write params/model_b.json and parity/model_b_cases.json from the Model B fit on all GLOBEM cohorts.

Run from the repo root on the credentialed machine:
    GLOBEM_DIR=/path/to/globem-1.1 python -m ml.export.model_b
The parameter file holds group-level aggregates only (no rows, no pids). Parity inputs are synthetic.
"""

from __future__ import annotations

import json
from datetime import date
from pathlib import Path

import numpy as np

from ml.model_b import globem, personal, train

ROOT = Path(__file__).resolve().parents[2]
N_CASES = 200
SEED = 11
MIN_WEEKDAY_MORNINGS = 5
FALLBACK_GROUP = {"fixed_weekday_wake": "regular", "otherwise": "middle"}


def build_params(fits: dict, cuts: list[float]) -> dict:
    caps = [*cuts, None]
    return {
        "schema_version": 1,
        "model": "bedtime_sleep_cost",
        "trained_on": "GLOBEM INS-W_1..4",
        "created": date.today().isoformat(),
        "target": "asleep_min",
        "feature_spec": [{
            "name": "bedtime_min", "type": "numeric", "scale": personal.UNIT_MIN,
            "definition": "time the person got into bed, in minutes after 00:00 of the evening's date "
                          "(01:00 the next morning = 1500); x = bedtime_min / scale",
        }],
        "groups": [
            {"name": g, "max_wake_sd_min": caps[i], "beta": fits[g]["beta"], "tau": fits[g]["tau"],
             "sigma": fits[g]["sigma"]}
            for i, g in enumerate(train.GROUPS)
        ],
        "group_rule": {
            "measure": "SD of wake time (minutes) over mornings before a weekday",
            "min_weekday_mornings": MIN_WEEKDAY_MORNINGS,
            "fallback": FALLBACK_GROUP,
        },
        "night_filter": {"min_asleep_min": globem.MIN_ASLEEP, "max_asleep_min": globem.MAX_ASLEEP},
        "personal": {
            "type": "normal_slope",
            "state": ["n", "sum_x", "sum_y", "sum_xx", "sum_xy"],
            "update": "after each valid night: x = bedtime_min / scale, y = asleep_min; n += 1, sum_x += x, "
                      "sum_y += y, sum_xx += x*x, sum_xy += x*y",
        },
        "prediction": "Sxx = sum_xx - sum_x^2/n, Sxy = sum_xy - sum_x*sum_y/n (both 0 when n < 2); "
                      "precision = 1/tau^2 + Sxx/sigma^2; mean = (beta/tau^2 + Sxy/sigma^2)/precision; "
                      "sd = precision^-0.5; for a bedtime delay [low, high] in minutes: "
                      "cost_low = -min(mean + z50*sd, 0) * low/scale, cost_high = -min(mean - z50*sd, 0) * high/scale",
        "z50": personal.Z50,
    }


def parity_cases(params: dict, n: int = N_CASES) -> list[dict]:
    rng = np.random.default_rng(SEED)
    groups = {g["name"]: g for g in params["groups"]}
    cases = []
    for _ in range(n):
        g = groups[rng.choice(list(groups))]
        k = int(rng.choice([0, 1, 2, 5, 14, 30]))
        bed0, slope = rng.normal(1500, 60), rng.normal(g["beta"], 2 * g["tau"])
        nights, s = [], personal.NightSums()
        for _ in range(k):
            bed = float(bed0 + rng.normal(0, 50))
            asleep = float(np.clip(430 + slope * (bed - bed0) / 30 + rng.normal(0, 50), 150, 800))
            nights.append([bed, asleep])
            s = s.add(bed, asleep)
        mean, sd = personal.slope_posterior(s, g["beta"], g["tau"], g["sigma"])
        low, high = sorted(rng.uniform(0, 60, 2))
        c_low, c_high = personal.sleep_cost(low, high, mean, sd)
        cases.append({"group": g["name"], "nights": nights, "delay_low_min": float(low),
                      "delay_high_min": float(high),
                      "expected": {"slope_mean": mean, "slope_sd": sd, "cost_low_min": c_low, "cost_high_min": c_high}})
    return cases


def main() -> None:
    nights = globem.build_nights(globem.load_sleep())
    cuts = train.cut_points(nights)
    nights["group"] = globem.assign_groups(nights, cuts, train.GROUPS)
    nights = nights[nights.group.isin(train.GROUPS)].reset_index(drop=True)
    params = build_params(train.fit_all(nights), cuts)
    (ROOT / "params").mkdir(exist_ok=True)
    (ROOT / "parity").mkdir(exist_ok=True)
    (ROOT / "params" / "model_b.json").write_text(json.dumps(params, indent=2) + "\n")
    parity = {"schema_version": 1, "model": params["model"], "rel_tol": 1e-6, "cases": parity_cases(params)}
    (ROOT / "parity" / "model_b_cases.json").write_text(json.dumps(parity, indent=1) + "\n")
    for g in params["groups"]:
        print(f"{g['name']:<10} beta={g['beta']:7.2f} tau={g['tau']:5.2f} sigma={g['sigma']:6.1f} "
              f"max_wake_sd={g['max_wake_sd_min']}")
    print(f"params/model_b.json and parity/model_b_cases.json written ({len(parity['cases'])} cases)")


if __name__ == "__main__":
    main()
