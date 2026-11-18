"""Figures for the Model A data preparation and model exploration report.

Run from the repo root:  python -m ml.model_a.report_figures
Writes every figure in English and Turkish (docs/figures/<name>_en.png, _tr.png) and the
numbers behind them to docs/figures/summary.json. Titles are left to the report captions.
"""

from __future__ import annotations

import json
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np
import pandas as pd
from lifelines import KaplanMeierFitter

from ml.model_a import evaluate as ev
from ml.model_a import personal
from ml.model_a.features import build_snapshots
from ml.model_a.sessions import build_sessions, drop_consecutive_duplicates, load_events, merge_reentries, pair_events
from ml.model_a.train import (DATA, evaluate_all, fit_scaler, fit_weibull, transform, weibull_lambda, weibull_params,
                              weibull_quantiles)

OUT = Path("docs/figures")
LANGS = ("en", "tr")
SERIES = ["#2a78d6", "#eb6834", "#1baf7a", "#eda100", "#e87ba4"]
POS, NEG = "#2a78d6", "#e34948"
INK2, GRID, AXIS = "#52514e", "#e1e0d9", "#c3c2b7"
MODELS = ["Baseline: personal median length", "Baseline: personal remaining", "Weibull AFT",
          "Weibull AFT + personal offset", "XGBoost AFT"]
MODEL_LABEL = {
    "en": ["Personal median length", "Personal remaining", "Weibull AFT", "Weibull AFT + personal offset", "XGBoost AFT"],
    "tr": ["Kişisel medyan süre", "Kişisel kalan süre", "Weibull AFT", "Weibull AFT + kişisel ofset", "XGBoost AFT"],
}

plt.rcParams.update({
    "font.family": "DejaVu Sans", "font.size": 9, "axes.labelcolor": INK2,
    "axes.edgecolor": AXIS, "axes.linewidth": 0.8, "axes.spines.top": False, "axes.spines.right": False,
    "axes.grid": True, "grid.color": GRID, "grid.linewidth": 0.6, "axes.axisbelow": True,
    "xtick.color": INK2, "ytick.color": INK2, "legend.frameon": False, "figure.dpi": 200,
})


def save(fig, name: str, lang: str) -> None:
    fig.tight_layout()
    fig.savefig(OUT / f"{name}_{lang}.png", bbox_inches="tight", facecolor="white")
    plt.close(fig)


def fig_duration(s: pd.DataFrame, lang: str) -> None:
    tr = lang == "tr"
    d = s.duration_s[s.duration_s > 0]
    # Integer-aligned log bins: timestamps have 1 s resolution, so plain log bins leave empty gaps.
    edges = np.unique(np.round(np.logspace(0, np.log10(d.max()), 60))) - 0.5
    fig, ax = plt.subplots(figsize=(6.4, 3.0))
    ax.hist(d, bins=edges, color=SERIES[0], edgecolor="white", linewidth=0.4)
    ax.set_xscale("log")
    med = s.duration_s.median()
    for x, label in [(med, f"{'medyan' if tr else 'median'} {med:.0f} s"),
                     (300, "5 dk (ilk landmark)" if tr else "5 min (first landmark)")]:
        ax.axvline(x, color=INK2, lw=1, ls="--")
        ax.text(x * 1.12, ax.get_ylim()[1] * 0.92, label, color=INK2, fontsize=8)
    ax.set_xlabel("Oturum süresi (saniye, log ölçek)" if tr else "Session duration (seconds, log scale)")
    ax.set_ylabel("Oturum sayısı" if tr else "Sessions")
    save(fig, "fig1_duration", lang)


def merge_gap_table(events: pd.DataFrame) -> pd.DataFrame:
    raw = pair_events(drop_consecutive_duplicates(events))
    rows = []
    for g in [0, 5, 10, 30, 60, 120]:
        m = merge_reentries(raw, g)
        dur = (m.end - m.start).dt.total_seconds() / 60
        rows.append({"gap_s": g, "sessions": len(m), **{f">{t} min": int((dur > t).sum()) for t in (5, 15, 30)}})
    return pd.DataFrame(rows)


def fig_merge_gap(tab: pd.DataFrame, lang: str) -> None:
    tr = lang == "tr"
    fig, ax = plt.subplots(figsize=(6.4, 3.0))
    for i, t in enumerate((5, 15, 30)):
        y = tab[f">{t} min"]
        ax.plot(tab.gap_s, y, color=SERIES[i], lw=2, marker="o", ms=5, label=f"> {t} {'dk' if tr else 'min'}")
        ax.text(tab.gap_s.iloc[-1] + 3, y.iloc[-1], f"> {t} {'dk' if tr else 'min'}", color=INK2, fontsize=8, va="center")
    ax.axvline(30, color=INK2, lw=1, ls="--")
    ax.set_yscale("log")
    ax.text(32, 14, "seçilen eşik: 30 s" if tr else "chosen gap: 30 s", color=INK2, fontsize=8)
    ax.set_xlabel("Yeniden giriş birleştirme eşiği (saniye)" if tr else "Re-entry merge gap (seconds)")
    ax.set_ylabel("Bu süreyi aşan oturum (log ölçek)" if tr else "Sessions longer than threshold (log scale)")
    ax.legend(loc="lower right", fontsize=8)
    save(fig, "fig2_merge_gap", lang)


def fig_km(L: pd.DataFrame, lang: str) -> None:
    tr = lang == "tr"
    fig, ax = plt.subplots(figsize=(6.4, 3.0))
    for i, t in enumerate((5, 15, 30)):
        d = L[L.t == t]
        sf = KaplanMeierFitter().fit(d.R, d.event).survival_function_.iloc[:, 0]
        sf = sf[sf.index <= 60]
        label = f"{t} dk'ya ulaşan (n = {len(d):,})" if tr else f"reached {t} min (n = {len(d):,})"
        ax.step(sf.index, sf.values, where="post", color=SERIES[i], lw=2, label=label)
    ax.axhline(0.5, color=INK2, lw=0.8, ls=":")
    ax.set_xlim(0, 60)
    ax.set_ylim(0, 1)
    ax.set_xlabel("Kalan süre R (dakika)" if tr else "Remaining time R (minutes)")
    ax.set_ylabel("P(oturum hâlâ açık)" if tr else "P(session still open)")
    ax.legend(fontsize=8)
    save(fig, "fig3_km", lang)


def km_quartiles(L: pd.DataFrame) -> dict:
    """Kaplan-Meier quartiles of remaining time per landmark (censoring handled)."""
    out = {}
    for t in (5, 15, 30):
        d = L[L.t == t]
        sf = KaplanMeierFitter().fit(d.R, d.event).survival_function_.iloc[:, 0]
        q = {p: float(sf.index[np.argmax(sf.values <= 1 - p)]) for p in (0.25, 0.5, 0.75)}
        out[t] = {"n": len(d), "q25": q[0.25], "median": q[0.5], "q75": q[0.75]}
    return out


def category_table(L: pd.DataFrame) -> pd.DataFrame:
    rows = []
    for cat, g in L[L.t == 5].groupby("category"):
        km = KaplanMeierFitter().fit(g.R, g.event)
        rows.append({"category": cat, "n": len(g), "km_median": float(km.median_survival_time_)})
    return pd.DataFrame(rows).sort_values("km_median")


def fig_category(tab: pd.DataFrame, lang: str) -> None:
    tr = lang == "tr"
    fig, ax = plt.subplots(figsize=(6.4, 3.2))
    ax.barh(tab.category, tab.km_median, color=SERIES[0], height=0.6)
    for y, (m, n) in enumerate(zip(tab.km_median, tab.n)):
        ax.text(m + 0.05, y, f"{m:.1f} {'dk' if tr else 'min'}  (n = {n:,})", va="center", color=INK2, fontsize=8)
    ax.set_xlim(0, tab.km_median.max() * 1.45)
    ax.grid(axis="y", visible=False)
    ax.set_xlabel("5 dk sonra medyan kalan süre (Kaplan-Meier, dakika)" if tr
                  else "Median remaining time after 5 min (Kaplan-Meier, minutes)")
    save(fig, "fig4_category", lang)


def fig_hour(share: pd.Series, lang: str) -> None:
    tr = lang == "tr"
    fig, ax = plt.subplots(figsize=(6.4, 2.8))
    colors = [SERIES[1] if (x >= 21 or x < 1) else SERIES[0] for x in share.index]
    ax.bar(share.index, share.values, color=colors, width=0.8)
    ax.set_xticks(range(0, 24, 2))
    ax.set_xlabel("Oturumun başladığı yerel saat (UTC-5)" if tr else "Local hour of session start (UTC-5)")
    ax.set_ylabel("5 dk'yı aşan oturum (%)" if tr else "% of sessions lasting > 5 min")
    ax.grid(axis="x", visible=False)
    save(fig, "fig5_hour", lang)


def fig_coefficients(params: dict, lang: str) -> None:
    tr = lang == "tr"
    c = pd.Series({k: v for k, v in params["lambda_coef"].items() if k != "intercept"}).sort_values()
    fig, ax = plt.subplots(figsize=(6.4, 4.2))
    ax.barh(c.index, c.values, color=[POS if v > 0 else NEG for v in c.values], height=0.6)
    ax.axvline(0, color=AXIS, lw=1)
    ax.grid(axis="y", visible=False)
    ax.set_xlabel("Log ölçekte katsayı (> 0: daha uzun kalan süre, < 0: daha kısa)" if tr
                  else "Coefficient on log scale (> 0: longer remaining time, < 0: shorter)")
    save(fig, "fig6_coefficients", lang)


def fig_mae(res: pd.DataFrame, lang: str) -> None:
    tr = lang == "tr"
    fig, axes = plt.subplots(1, 3, figsize=(6.6, 2.9))
    for ax, group in zip(axes, ("t=5", "t=15", "t=30")):
        r = res[(res.split == "chronological 80/20") & (res.group == group)].set_index("model").loc[MODELS]
        ax.bar(range(len(MODELS)), r.mae, color=SERIES, width=0.75)
        for i, v in enumerate(r.mae):
            ax.text(i, v, f"{v:.2f}" if group == "t=5" else f"{v:.1f}", ha="center", va="bottom", fontsize=7, color=INK2)
        ax.set_xticks([])
        ax.set_title(f"{group} (n = {int(r.n.iloc[0])})", fontsize=9, loc="left")
        ax.grid(axis="x", visible=False)
    axes[0].set_ylabel("Tamamlanan oturumlarda MAE (dk)" if tr else "MAE on completed sessions (min)")
    handles = [plt.Rectangle((0, 0), 1, 1, color=c) for c in SERIES]
    fig.legend(handles, MODEL_LABEL[lang], loc="lower center", ncol=3, fontsize=7.5, bbox_to_anchor=(0.5, -0.12))
    save(fig, "fig7_mae", lang)


def fig_coverage(res: pd.DataFrame, lang: str) -> None:
    tr = lang == "tr"
    splits = [("chronological 80/20", "kronolojik 80/20" if tr else "chronological 80/20"),
              ("user-held-out (5-fold mean)", "kullanıcı dışarıda, 5-fold" if tr else "user-held-out, 5-fold")]
    fig, ax = plt.subplots(figsize=(6.4, 2.8))
    for j, (split, label) in enumerate(splits):
        r = res[(res.split == split) & (res.group == "all landmarks")].set_index("model").loc[MODELS[1:]]
        ax.plot(r.coverage, np.arange(4) + (j - 0.5) * 0.18, "o", ms=8, color=SERIES[j], label=label,
                markeredgecolor="white", markeredgewidth=1.5)
    ax.axvline(0.5, color=INK2, lw=1, ls="--")
    ax.set_yticks(range(4))
    ax.set_yticklabels(MODEL_LABEL[lang][1:])
    ax.set_xlim(0.40, 0.56)
    ax.set_xlabel("Tahmin edilen %25-75 aralığına düşen tamamlanmış oturum oranı (hedef 0,50)" if tr
                  else "Share of completed sessions inside the predicted 25-75% interval (target 0.50)")
    ax.legend(loc="upper center", bbox_to_anchor=(0.5, -0.25), ncol=2, fontsize=8)
    save(fig, "fig8_coverage", lang)


def chrono_predictions(s: pd.DataFrame, L: pd.DataFrame) -> tuple[pd.DataFrame, dict, np.ndarray, np.ndarray, float]:
    s_tr = s[ev.chronological_split(s)]
    in_tr = L.sid.isin(s_tr.sid).to_numpy()
    tr, te = L[in_tr], L[~in_tr].reset_index(drop=True)
    scaler = fit_scaler(tr)
    Xtr, Xte = transform(tr, scaler), transform(te, scaler)
    coef, rho_log = weibull_params(fit_weibull(Xtr, tr))
    rho = np.exp(rho_log)
    lam_tr, lam_te = weibull_lambda(coef, Xtr), weibull_lambda(coef, Xte)
    u_tr, u_te = personal.update_rows(tr, lam_tr, rho), personal.update_rows(te, lam_te, rho)
    a = personal.fit_prior_shape(u_tr)
    n_ev, expo = personal.online_state(te, pd.concat([u_tr, u_te]))
    th = personal.theta(a, n_ev, expo)
    preds = {"Weibull AFT": weibull_quantiles(coef, rho_log, Xte),
             "Weibull AFT + personal offset": personal.quantiles(lam_te, rho, th, ev.QUANTILES)}
    return te, preds, th, n_ev, a


def calibration_table(te: pd.DataFrame, preds: dict) -> dict:
    out = {}
    for name, q in preds.items():
        med = q[:, 1]
        bins = pd.qcut(med, 8, labels=False, duplicates="drop")
        rows = []
        for b in np.unique(bins):
            m = bins == b
            km = KaplanMeierFitter().fit(te.R[m], te.event[m])
            rows.append({"pred": float(np.median(med[m])), "obs": float(km.median_survival_time_), "n": int(m.sum())})
        out[name] = rows
    return out


def fig_calibration(cal: dict, lang: str) -> None:
    tr = lang == "tr"
    fig, ax = plt.subplots(figsize=(4.6, 3.6))
    for i, (name, rows) in enumerate(cal.items()):
        ax.plot([r["pred"] for r in rows], [r["obs"] for r in rows], "o-", color=SERIES[i + 2], lw=2, ms=6,
                label=MODEL_LABEL[lang][MODELS.index(name)], markeredgecolor="white")
    lim = [0.5, 12]
    ax.plot(lim, lim, color=INK2, lw=1, ls="--")
    ax.set_xscale("log"); ax.set_yscale("log")
    ax.set_xlim(lim); ax.set_ylim(lim)
    ax.set_xlabel("Tahmin edilen medyan kalan süre (dk)" if tr else "Predicted median remaining (min)")
    ax.set_ylabel("Gözlenen medyan (Kaplan-Meier, dk)" if tr else "Observed median (Kaplan-Meier, min)")
    ax.legend(fontsize=7.5, loc="upper left")
    save(fig, "fig9_calibration", lang)


def theta_per_user(te: pd.DataFrame, th: np.ndarray, n_ev: np.ndarray) -> pd.Series:
    last = pd.DataFrame({"user_id": te.user_id, "theta": th, "n": n_ev, "moment": te.start}).sort_values("moment")
    last = last.groupby("user_id").last()
    return last.theta[last.n > 0]


def fig_theta(theta: pd.Series, lang: str) -> None:
    tr = lang == "tr"
    fig, ax = plt.subplots(figsize=(6.4, 2.8))
    ax.hist(theta, bins=30, color=SERIES[0], edgecolor="white", linewidth=0.4)
    ax.axvline(1, color=INK2, lw=1, ls="--")
    ax.text(1.01, ax.get_ylim()[1] * 0.9, "theta = 1 (popülasyon modeli)" if tr else "theta = 1 (population model)",
            color=INK2, fontsize=8)
    ax.set_xlabel("Kullanıcının son test tahminindeki theta (< 1: beklenenden uzun oturumlar)" if tr
                  else "Personal theta at the user's last test prediction (< 1: longer sessions than expected)")
    ax.set_ylabel("Kullanıcı sayısı" if tr else "Users")
    save(fig, "fig10_theta", lang)


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    events = load_events(DATA)
    s = build_sessions(events)
    s["sid"] = np.arange(len(s))
    L = build_snapshots(s)
    params = json.loads(Path("params/model_a.json").read_text(encoding="utf-8"))

    gaps = merge_gap_table(events)
    cats = category_table(L)
    hour = (s.duration_min > 5).groupby(s.local_start.dt.hour).mean() * 100

    table, boot = evaluate_all(s, L)
    res = table.reset_index()

    te, preds, th, n_ev, a = chrono_predictions(s, L)
    cal = calibration_table(te, preds)
    theta = theta_per_user(te, th, n_ev)

    for lang in LANGS:
        fig_duration(s, lang)
        fig_merge_gap(gaps, lang)
        fig_km(L, lang)
        fig_category(cats, lang)
        fig_hour(hour, lang)
        fig_coefficients(params, lang)
        fig_mae(res, lang)
        fig_coverage(res, lang)
        fig_calibration(cal, lang)
        fig_theta(theta, lang)

    summary = {
        "event_type_share": events.event_type.value_counts(normalize=True).round(4).to_dict(),
        "merge_gap": gaps.to_dict("records"),
        "category_t5": cats.to_dict("records"),
        "km_remaining_quartiles": km_quartiles(L),
        "snapshots": {"total": len(L), "per_landmark": L.t.value_counts().sort_index().to_dict(),
                      "censored_pct": round(100 * (1 - L.event.mean()), 2)},
        "bootstrap": boot.round(4).to_dict("records"),
        "hour_share_gt5": {int(k): round(float(v), 2) for k, v in hour.items()},
        "calibration": cal,
        "theta": {"prior_shape": a, "users": len(theta),
                  "q05_q25_q50_q75_q95": theta.quantile([0.05, 0.25, 0.5, 0.75, 0.95]).round(3).tolist()},
        "results": res.round(4).to_dict("records"),
    }
    (OUT / "summary.json").write_text(json.dumps(summary, indent=2, default=float), encoding="utf-8")


if __name__ == "__main__":
    main()
