import json
from pathlib import Path

import pytest

from ml.model_b import personal, train
from ml.model_b.personal import NightSums
from ml.model_b.synthetic import make_nights

ROOT = Path(__file__).resolve().parents[2]


def test_fit_recovers_known_parameters_from_synthetic_nights():
    fit = train.fit_group(make_nights(beta=-15.0, tau=7.0, sigma=60.0))
    assert fit["beta"] == pytest.approx(-15.0, abs=1.0)
    assert fit["tau"] == pytest.approx(7.0, abs=2.0)
    assert fit["sigma"] == pytest.approx(60.0, abs=2.0)


def test_no_nights_gives_the_group_prior():
    mean, sd = personal.slope_posterior(NightSums(), beta=-15.0, tau=6.0, sigma=70.0)
    assert (mean, sd) == pytest.approx((-15.0, 6.0))


def test_own_nights_pull_the_slope_and_shrink_its_sd():
    s = NightSums()
    for k in range(60):
        bed = 1440 + (k % 5) * 30
        s = s.add(bed, 450 - 2.0 * (bed - 1440))  # loses 60 min of sleep per 30 min later
    mean, sd = personal.slope_posterior(s, beta=-15.0, tau=6.0, sigma=70.0)
    assert mean < -15.0 and sd < 6.0


def test_same_bedtime_every_night_teaches_nothing():
    s = NightSums()
    for asleep in (400, 420, 470):
        s = s.add(1500, asleep)
    assert personal.slope_posterior(s, -15.0, 6.0, 70.0) == pytest.approx((-15.0, 6.0))


def test_sleep_cost_is_zero_without_delay_and_grows_with_it():
    assert personal.sleep_cost(0, 0, -15.0, 6.0) == (0.0, 0.0)
    low, high = personal.sleep_cost(10, 40, -15.0, 6.0)
    assert 0 < low < high


def test_sleep_cost_never_negative_for_a_positive_slope():
    assert personal.sleep_cost(10, 40, 5.0, 1.0) == (0.0, 0.0)


@pytest.mark.skipif(not (ROOT / "parity" / "model_b_cases.json").exists(), reason="run ml.export.model_b first")
def test_parity_cases_match_the_python_runtime():
    params = json.loads((ROOT / "params" / "model_b.json").read_text())
    groups = {g["name"]: g for g in params["groups"]}
    for case in json.loads((ROOT / "parity" / "model_b_cases.json").read_text())["cases"]:
        g, s = groups[case["group"]], NightSums()
        for bed, asleep in case["nights"]:
            s = s.add(bed, asleep)
        mean, sd = personal.slope_posterior(s, g["beta"], g["tau"], g["sigma"])
        low, high = personal.sleep_cost(case["delay_low_min"], case["delay_high_min"], mean, sd)
        exp = case["expected"]
        assert (mean, sd, low, high) == pytest.approx(
            (exp["slope_mean"], exp["slope_sd"], exp["cost_low_min"], exp["cost_high_min"]), rel=1e-9, abs=1e-12)
