"""Recompute parity cases from params/model_a.json alone, the way the Kotlin runtime will."""

import json
import math
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
PARAMS = ROOT / "params" / "model_a.json"
CASES = ROOT / "parity" / "model_a_cases.json"


def predict(params: dict, x: dict, q: float, state: dict | None = None) -> float:
    lin = params["lambda_coef"]["intercept"]
    for f in params["feature_spec"]:
        if f["type"] == "numeric":
            v = x[f["name"]] if x[f["name"]] is not None else f["fill"]
            lin += params["lambda_coef"][f["name"]] * (v - f["mean"]) / f["std"]
        elif f["type"] == "binary":
            lin += params["lambda_coef"][f["name"]] * x[f["name"]]
        elif f["type"] == "one_hot" and x["category"] != f["reference"]:
            lin += params["lambda_coef"][f["prefix"] + x["category"]]
    lam, rho = math.exp(lin), math.exp(params["rho_log"])
    a = params["personal"]["prior_shape"]
    state = state or {"n_events": 0.0, "exposure": 0.0}
    theta = (a + state["n_events"]) / (a + state["exposure"])
    return lam * (-math.log(1 - q) / theta) ** (1 / rho)


@pytest.mark.skipif(not PARAMS.exists(), reason="run python -m ml.export.model_a first")
def test_params_reproduce_parity_cases():
    params = json.loads(PARAMS.read_text(encoding="utf-8"))
    parity = json.loads(CASES.read_text(encoding="utf-8"))
    for case in parity["cases"]:
        for q, key in zip(parity["quantiles"], ["q25", "q50", "q75"]):
            assert predict(params, case["input"], q, case["personal"]) == pytest.approx(
                case["expected"][key], rel=parity["rel_tol"])


def test_params_have_contract_header():
    params = json.loads(PARAMS.read_text(encoding="utf-8"))
    for field in ["schema_version", "model", "trained_on", "created", "feature_spec"]:
        assert field in params
