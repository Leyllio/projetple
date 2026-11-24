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
    figure, axes = plt.subplots(figsize=(9, 6))
    axes.scatter(expected, observed, s=8, alpha=0.4)
    limit = max(expected + observed + [1.0])
    axes.plot([0, limit], [intercept, slope * limit + intercept], color="red")
    axes.set_xlabel("prevision")
    axes.set_ylabel("observe")
    axes.set_title("Match-ups: observe vs prevision")
    figure.tight_layout()
    figure.savefig(path, dpi=150)
    return True


def main():
    parser = argparse.ArgumentParser(description="Analyse observé vs prévu")
    parser.add_argument("input")
    parser.add_argument("output", nargs="?", default="resultat.svg")
    args = parser.parse_args()
    rows = load_rows(args.input)
    if not rows:
        print("Aucune ligne valide dans %s" % args.input, file=sys.stderr)
        return 1
    slope, intercept, r_squared, mean_x = regression(rows)
    print("points=%d" % len(rows))
    print("pente=%.6f" % slope)
    print("ordonnee=%.6f" % intercept)
    print("R2=%.6f" % r_squared)
    print("prevision_moyenne=%.3f" % mean_x)
    outliers = sorted(rows, key=lambda item: abs(item[1] - (slope * item[0] + intercept)), reverse=True)[:5]
    for expected, observed, source, target in outliers:
        print("outlier=%s;%s prevision=%.3f observe=%.3f" % (source, target, expected, observed))
    write_svg(rows, slope, intercept, args.output)
    if args.output.endswith(".png"):
        if write_png(rows, slope, intercept, args.output):
            print("png=%s" % args.output)
        else:
            print("matplotlib absent, SVG ecrit: %s" % args.output)
    else:
        print("svg=%s" % args.output)
    return 0


if __name__ == "__main__":
    sys.exit(main())
