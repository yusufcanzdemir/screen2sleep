"""Fit Model B on GLOBEM and evaluate it. Prints aggregates only.

Run from the repo root on the credentialed machine:
    GLOBEM_DIR=/path/to/globem-1.1 python -m ml.model_b.train

Steps
1. Groups: tertiles of each person's weekday wake-time SD; cut points from the discovery cohorts (W1-2).
2. Per group, a random-slope mixed model  asleep ~ bed_w + bed_b + next_weekday + cohort, (1 + bed_w | pid);
   beta_g = the fixed bed_w slope, tau_g = SD of the personal slope, sigma_g = residual SD.
3. Discovery (W1-2) -> confirmation (W3-4): the group slopes must replicate in sign and order.
4. Prediction check on each person's last 30% of nights: asleep minus the person's training mean, predicted
   from the bedtime deviation with slope 0 (personal mean), the global slope, the group slope, and the online
   personal posterior (earlier nights only).
"""

from __future__ import annotations

import json
import warnings

import numpy as np
import pandas as pd
import statsmodels.formula.api as smf

from ml.model_b import globem, personal

warnings.filterwarnings("ignore")
GROUPS = ["regular", "middle", "irregular"]
TEST_FRACTION = 0.3


def cut_points(nights: pd.DataFrame) -> list[float]:
    sd = globem.wake_regularity(nights[nights.cohort.isin(globem.DISCOVERY)]).dropna()
    return [float(v) for v in sd.quantile([1 / 3, 2 / 3])]


def fit_group(m: pd.DataFrame) -> dict:
    m = m.copy()
    pm = m.groupby("pid").bed.transform("mean")
    m["bed_w"], m["bed_b"] = (m.bed - pm) / personal.UNIT_MIN, (pm - pm.mean()) / personal.UNIT_MIN
    m["cohort"] = m.cohort.astype(str)
    f = "asleep ~ bed_w + bed_b + next_weekday" + (" + C(cohort)" if m.cohort.nunique() > 1 else "")
    r = smf.mixedlm(f, m, groups=m.pid, re_formula="~bed_w").fit(reml=True, method="lbfgs")
    lo, hi = r.conf_int().loc["bed_w"]
    return {"beta": float(r.params["bed_w"]), "ci": [float(lo), float(hi)],
            "tau": float(np.sqrt(max(r.cov_re.iloc[1, 1], 1e-6))), "sigma": float(np.sqrt(r.scale)),
            "converged": bool(r.converged), "n_people": int(m.pid.nunique()), "n_nights": int(len(m))}


def fit_all(nights: pd.DataFrame) -> dict:
    return {g: fit_group(nights[nights.group == g]) for g in GROUPS}


def evaluate(nights: pd.DataFrame, fits: dict, global_beta: float) -> dict:
    rank = nights.groupby("pid").cumcount()
    size = nights.groupby("pid").bed.transform("size")
    test = rank >= (1 - TEST_FRACTION) * size
    beta = {g: f["beta"] for g, f in fits.items()}
    tau = {g: f["tau"] for g, f in fits.items()}
    sigma = {g: f["sigma"] for g, f in fits.items()}
    online = personal.online_slopes(nights, beta, tau, sigma)

    train = nights[~test]
    mean_bed = nights.pid.map(train.groupby("pid").bed.mean())
    mean_asleep = nights.pid.map(train.groupby("pid").asleep.mean())
    x = ((nights.bed - mean_bed) / personal.UNIT_MIN)[test].to_numpy()
    y = (nights.asleep - mean_asleep)[test].to_numpy()
    slopes = {
        "personal mean (slope 0)": np.zeros(test.sum()),
        "global slope": np.full(test.sum(), global_beta),
        "group slope": nights.group.map(beta)[test].to_numpy(),
        "personal online slope": online[test.to_numpy()],
    }
    out = {"n_nights": int(test.sum()), "n_people": int(nights[test].pid.nunique())}
    late = x > 1  # nights at least 30 min later than usual: where the nudge matters
    for name, b in slopes.items():
        err = np.abs(y - b * x)
        out[name] = {"mae": round(float(err.mean()), 2), "mae_late_nights": round(float(err[late].mean()), 2)}
    out["n_late_nights"] = int(late.sum())
    return out


def main() -> dict:
    nights = globem.build_nights(globem.load_sleep())
    cuts = cut_points(nights)
    nights["group"] = globem.assign_groups(nights, cuts, GROUPS)
    nights = nights[nights.group.isin(GROUPS)].reset_index(drop=True)
    disc, conf = nights[nights.cohort.isin(globem.DISCOVERY)], nights[~nights.cohort.isin(globem.DISCOVERY)]

    report = {"cut_points_wake_sd_min": [round(c, 1) for c in cuts],
              "nights": int(len(nights)), "people": int(nights.pid.nunique())}
    report["discovery"] = fit_all(disc)
    report["confirmation"] = fit_all(conf)
    order = lambda fits: [g for g, _ in sorted(fits.items(), key=lambda kv: kv[1]["beta"])]
    report["replicated"] = bool(
        all(f["ci"][1] < 0 for f in report["confirmation"].values())
        and order(report["discovery"]) == order(report["confirmation"]))
    report["final"] = fit_all(nights)
    global_beta = fit_group(nights)["beta"]
    report["global_beta"] = global_beta
    report["evaluation_confirmation"] = evaluate(conf.reset_index(drop=True), report["discovery"],
                                                 fit_group(disc)["beta"])
    print(json.dumps(report, indent=1, default=lambda v: round(v, 3) if isinstance(v, float) else v))
    return report


if __name__ == "__main__":
    main()
