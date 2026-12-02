import argparse
import csv
import json
import sys


MIN_COLUMNS = 8


def analyze_stream(stream, sample_every=1_000_000, total_occurrences=None):
    if sample_every < 1:
        raise ValueError("sample_every must be positive")
    if total_occurrences is not None and total_occurrences <= 0:
        raise ValueError("total_occurrences must be positive")

    count = 0
    mean_expected = 0.0
    mean_observed = 0.0
    variance_expected = 0.0
    variance_observed = 0.0
    covariance = 0.0
    chi_square = 0.0
    sample = []

    for fields in csv.reader(stream, delimiter=";"):
        if len(fields) < MIN_COLUMNS:
            continue
        try:
            observed = float(fields[2])
            if total_occurrences is None:
                expected = float(fields[7])
            else:
                expected = int(fields[5]) * int(fields[6]) / total_occurrences
        except ValueError:
            continue

        count += 1
        delta_expected = expected - mean_expected
        delta_observed = observed - mean_observed
        mean_expected += delta_expected / count
        mean_observed += delta_observed / count
        variance_expected += delta_expected * (expected - mean_expected)
        variance_observed += delta_observed * (observed - mean_observed)
        covariance += delta_expected * (observed - mean_observed)

        if expected > 0:
            chi_square += (observed - expected) ** 2 / expected
        if count == 1 or count % sample_every == 0:
            sample_fields = fields[:MIN_COLUMNS]
            if total_occurrences is not None:
                sample_fields[7] = repr(expected)
            sample.append(tuple(sample_fields))

    if count == 0:
        raise ValueError("no valid statistics rows")

    slope = covariance / variance_expected if variance_expected else 0.0
    intercept = mean_observed - slope * mean_expected
    denominator = variance_expected * variance_observed
    r_squared = covariance**2 / denominator if denominator else 0.0
    degrees_of_freedom = max(0, count - 2)

    summary = {
        "points": count,
        "slope": slope,
        "intercept": intercept,
        "r_squared": r_squared,
        "mean_expected": mean_expected,
        "chi_square": chi_square,
        "degrees_of_freedom": degrees_of_freedom,
        "chi_square_per_df": chi_square / degrees_of_freedom if degrees_of_freedom else 0.0,
    }
    return summary, sample


def main():
    parser = argparse.ArgumentParser(description="Streaming analysis of observed vs expected counts")
    parser.add_argument("input", help="input CSV path, or - to read stdin")
    parser.add_argument("--summary", required=True, help="path for the summary JSON")
    parser.add_argument("--sample", required=True, help="path for a sampled CSV")
    parser.add_argument("--sample-every", type=int, default=1_000_000)
    parser.add_argument(
        "--total-occurrences",
        type=int,
        help="recompute expected from count_u and count_v using this denominator",
    )
    args = parser.parse_args()

    if args.input == "-":
        stream = sys.stdin
    else:
        stream = open(args.input, newline="", encoding="utf-8")
    try:
        summary, sample = analyze_stream(stream, args.sample_every, args.total_occurrences)
    finally:
        if stream is not sys.stdin:
            stream.close()

    with open(args.summary, "w", encoding="utf-8") as handle:
        json.dump(summary, handle, indent=2)
        handle.write("\n")
    with open(args.sample, "w", newline="", encoding="utf-8") as handle:
        writer = csv.writer(handle, delimiter=";", lineterminator="\n")
        writer.writerow(("u", "v", "observed", "win_u", "win_v", "count_u", "count_v", "expected"))
        writer.writerows(sample)

    print(json.dumps(summary, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
