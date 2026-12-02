import io
import unittest

from analyse_stream import analyze_stream


class AnalyzeStreamTests(unittest.TestCase):
    def test_computes_regression_and_samples_without_retaining_all_rows(self):
        data = io.StringIO(
            "u1;v1;3;0;0;1;1;1.000\n"
            "u2;v2;5;0;0;2;2;2.000\n"
            "u3;v3;7;0;0;3;3;3.000\n"
        )

        summary, sample = analyze_stream(data, sample_every=2)

        self.assertEqual(summary["points"], 3)
        self.assertAlmostEqual(summary["slope"], 2.0)
        self.assertAlmostEqual(summary["intercept"], 1.0)
        self.assertAlmostEqual(summary["r_squared"], 1.0)
        self.assertEqual(len(sample), 2)
        self.assertEqual(sample[1], ("u2", "v2", "5", "0", "0", "2", "2", "2.000"))

    def test_skips_malformed_rows_and_handles_zero_predictions(self):
        data = io.StringIO(
            "not;a;row\n"
            "u;v;4;0;0;1;1;0.000\n"
        )

        summary, sample = analyze_stream(data, sample_every=10)

        self.assertEqual(summary["points"], 1)
        self.assertEqual(summary["chi_square"], 0.0)
        self.assertEqual(summary["degrees_of_freedom"], 0)
        self.assertEqual(len(sample), 1)

    def test_recomputes_expected_from_node_counts(self):
        data = io.StringIO(
            "u1;v1;3;0;0;2;2;0.000\n"
            "u2;v2;5;0;0;2;8;0.000\n"
        )

        summary, sample = analyze_stream(data, sample_every=1, total_occurrences=4)

        self.assertAlmostEqual(summary["mean_expected"], 2.5)
        self.assertEqual(sample[0][7], "1.0")
        self.assertEqual(sample[1][7], "4.0")

    def test_rejects_nonpositive_total_occurrences(self):
        with self.assertRaises(ValueError):
            analyze_stream(io.StringIO(""), total_occurrences=0)


if __name__ == "__main__":
    unittest.main()
