import argparse
import csv
import sys


def load_rows(path):
    rows = []
    with open(path, newline="", encoding="utf-8") as handle:
        for values in csv.reader(handle, delimiter=";"):
            if len(values) < 8:
                continue
            try:
                observed = float(values[2])
                expected = float(values[7])
            except ValueError:
                continue
            rows.append((expected, observed, values[0], values[1]))
    return rows


def regression(rows):
    count = len(rows)
    if count == 0:
        return 0.0, 0.0, 0.0, 0.0
    mean_x = sum(item[0] for item in rows) / count
    mean_y = sum(item[1] for item in rows) / count
    covariance = sum((item[0] - mean_x) * (item[1] - mean_y) for item in rows)
    variance = sum((item[0] - mean_x) ** 2 for item in rows)
    slope = covariance / variance if variance else 0.0
    intercept = mean_y - slope * mean_x
    residual_sum = sum((item[1] - (slope * item[0] + intercept)) ** 2 for item in rows)
    total_sum = sum((item[1] - mean_y) ** 2 for item in rows)
    r_squared = 1.0 - residual_sum / total_sum if total_sum else 0.0
    return slope, intercept, r_squared, mean_x


def chi_square_test(rows, slope, intercept):
    """Test χ² sur les résidus pour vérifier l'hypothèse d'uniformité.
    
    Hypothèse nulle : les rencontres sont uniformes (observé = prévu)
    Statistique χ² = Σ (observé - prévu)² / prévu
    """
    if not rows:
        return 0.0, 0, 0
    
    chi_square = 0.0
    degrees_of_freedom = len(rows) - 2  # -2 pour pente et ordonnée
    
    for expected, observed, _, _ in rows:
        if expected > 0:
            residual = observed - expected
            chi_square += (residual ** 2) / expected
    
    return chi_square, degrees_of_freedom, len(rows)


def analyze_residuals(rows, slope, intercept):
    """Analyse détaillée des résidus.
    
    Returns:
        dict: statistiques des résidus
    """
    if not rows:
        return {}
    
    residuals = []
    relative_errors = []
    
    for expected, observed, _, _ in rows:
        residual = observed - expected
        residuals.append(residual)
        
        if expected > 0:
            relative_error = abs(residual) / expected
            relative_errors.append((relative_error, expected, observed))
    
    if not residuals:
        return {}
    
    # Statistiques de base
    mean_residual = sum(residuals) / len(residuals)
    residuals_squared = [r ** 2 for r in residuals]
    variance = sum(residuals_squared) / len(residuals) - mean_residual ** 2
    std_dev = variance ** 0.5 if variance > 0 else 0.0
    
    # Outliers par résidu relatif
    relative_errors_sorted = sorted(relative_errors, key=lambda x: x[0], reverse=True)[:10]
    
    return {
        'mean_residual': mean_residual,
        'std_dev': std_dev,
        'max_absolute_residual': max(abs(r) for r in residuals),
        'top_outliers_relative': relative_errors_sorted
    }


def write_svg(rows, slope, intercept, path):
    width, height = 900, 650
    left, bottom = 80, 60
    plot_width, plot_height = width - left - 40, height - bottom - 60
    max_x = max([abs(item[0]) for item in rows] + [1.0]) * 1.05
    max_y = max([abs(item[1]) for item in rows] + [1.0]) * 1.05

    def px(value):
        return left + value / max_x * plot_width

    def py(value):
        return height - bottom - value / max_y * plot_height

    parts = [
        '<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d">' % (width, height),
        '<rect width="100%" height="100%" fill="white"/>',
        '<line x1="%d" y1="%d" x2="%d" y2="%d" stroke="black"/>' % (left, height - bottom, width - 40, height - bottom),
        '<line x1="%d" y1="%d" x2="%d" y2="%d" stroke="black"/>' % (left, height - bottom, left, 40),
        '<text x="%d" y="%d" font-size="14">prevision</text>' % (width / 2, height - 20),
        '<text x="15" y="%d" font-size="14" transform="rotate(-90 15 %d)">observe</text>' % (height / 2, height / 2),
        '<text x="%d" y="25" font-size="16">Regression: y = %.3f x + %.3f</text>' % (left, slope, intercept),
    ]
    if slope:
        parts.append('<line x1="%.2f" y1="%.2f" x2="%.2f" y2="%.2f" stroke="red" stroke-width="2"/>' % (
            px(0), py(intercept), px(max_x), py(slope * max_x + intercept)))
    for expected, observed, _, _ in rows[:20000]:
        parts.append('<circle cx="%.2f" cy="%.2f" r="2" fill="steelblue" fill-opacity="0.5"/>' % (
            px(expected), py(observed)))
    parts.append('</svg>')
    with open(path, "w", encoding="utf-8") as handle:
        handle.write("\n".join(parts) + "\n")


def write_png(rows, slope, intercept, path):
    try:
        import matplotlib
        matplotlib.use("Agg")
        import matplotlib.pyplot as plt
    except ImportError:
        return False
    expected = [item[0] for item in rows]
    observed = [item[1] for item in rows]
    figure, axes = plt.subplots(figsize=(10, 7))
    axes.scatter(expected, observed, s=14, alpha=0.45, color="steelblue", label="Match-ups observés")

    max_expected = max(expected + [1.0])
    max_observed = max(observed + [1.0])
    axes.plot(
        [0, max_expected],
        [intercept, slope * max_expected + intercept],
        color="crimson",
        linewidth=2,
        label=f"Régression : y = {slope:.3f}x + {intercept:.3f} (R² = {regression(rows)[2]:.3f})",
    )
    equality_limit = min(max_expected, max_observed)
    axes.plot(
        [0, equality_limit],
        [0, equality_limit],
        color="gray",
        linestyle="--",
        linewidth=1.2,
        label="Égalité : observé = attendu",
    )
    axes.set_xlim(left=0)
    axes.set_ylim(bottom=0)
    axes.set_xlabel("Nombre de rencontres attendu")
    axes.set_ylabel("Nombre de rencontres observé")
    axes.set_title("Matchmaking Clash Royale — observé vs attendu")
    axes.grid(True, linestyle=":", alpha=0.5)
    axes.legend(loc="best", fontsize="small")
    figure.tight_layout()
    figure.savefig(path, dpi=150)
    plt.close(figure)
    return True


def main():
    parser = argparse.ArgumentParser(description="Analyse observé vs prévu")
    parser.add_argument("input")
    parser.add_argument("output", nargs="?", default="resultat.svg")
    parser.add_argument("--chi2", action="store_true", help="Calculer le test statistique χ²")
    parser.add_argument("--details", action="store_true", help="Afficher les détails des résidus")
    args = parser.parse_args()
    
    rows = load_rows(args.input)
    if not rows:
        print("Aucune ligne valide dans %s" % args.input, file=sys.stderr)
        return 1
    
    # Régression linéaire
    slope, intercept, r_squared, mean_x = regression(rows)
    
    # Affichage des résultats de base
    print("=" * 60)
    print("RÉSULTATS DE RÉGRESSION LINÉAIRE")
    print("=" * 60)
    print("points=%d" % len(rows))
    print("pente=%.6f" % slope)
    print("ordonnee=%.6f" % intercept)
    print("R2=%.6f" % r_squared)
    print("prevision_moyenne=%.3f" % mean_x)
    
    # Outliers par résidu absolu
    outliers = sorted(rows, key=lambda item: abs(item[1] - (slope * item[0] + intercept)), reverse=True)[:5]
    print("\nTOP 5 OUTLIERS (résidu absolu) :")
    for expected, observed, source, target in outliers:
        residual = observed - expected
        print(f"  {source};{target}: prévu={expected:.3f}, observé={observed:.3f}, résidu={residual:+.3f}")
    
    # Test χ² si demandé
    if args.chi2:
        print("\n" + "=" * 60)
        print("TEST STATISTIQUE χ² (Chi-deux)")
        print("=" * 60)
        chi_square, df, n = chi_square_test(rows, slope, intercept)
        print(f"Statistique χ² = {chi_square:.4f}")
        print(f"Degrés de liberté = {df}")
        print(f"Nombre de points = {n}")
        print(f"χ² par degré de liberté = {chi_square/df:.4f}")
        print("\nInterprétation :")
        print("  Si χ²/dof ≈ 1: bonne adéquation avec l'hypothèse d'uniformité")
        print("  Si χ²/dof >> 1: rejet de l'hypothèse (biais de matchmaking)")
        print("  Si χ²/dof << 1: sur-ajustement ou erreurs de mesure")
    
    # Analyse détaillée des résidus si demandé
    if args.details:
        residuals = analyze_residuals(rows, slope, intercept)
        if residuals:
            print("\n" + "=" * 60)
            print("ANALYSE DÉTAILLÉE DES RÉSIDUS")
            print("=" * 60)
            print(f"Moyenne des résidus: {residuals['mean_residual']:.4f}")
            print(f"Écart-type: {residuals['std_dev']:.4f}")
            print(f"Résidu absolu maximal: {residuals['max_absolute_residual']:.4f}")
            
            print("\nTOP 10 OUTLIERS (erreur relative) :")
            for rel_error, expected, observed in residuals['top_outliers_relative']:
                print(f"  prévu={expected:.3f}, observé={observed:.3f}, erreur_rel={rel_error:.2%}")
    
    print("\n" + "=" * 60)
    print("GÉNÉRATION GRAPHIQUE")
    print("=" * 60)
    if args.output.endswith(".png"):
        if write_png(rows, slope, intercept, args.output):
            print(f"PNG généré avec matplotlib: {args.output}")
        else:
            print("Matplotlib est requis pour produire un PNG. Installez les dépendances avec "
                  "'python3 -m pip install -r requirements.txt'.", file=sys.stderr)
            return 2
    else:
        write_svg(rows, slope, intercept, args.output)
        print(f"Graphique SVG généré: {args.output}")
    
    print("\nAnalyse terminée avec succès !")
    return 0


if __name__ == "__main__":
    sys.exit(main())
