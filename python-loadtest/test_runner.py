import unittest

from runner import should_use_renewal, summarize


class RunnerRenewalTest(unittest.TestCase):

    def test_deterministic_eighty_percent_renewal_schedule(self):
        slots = [index for index in range(10) if should_use_renewal(index, 0.80)]
        self.assertEqual([1, 2, 3, 4, 6, 7, 8, 9], slots)
        self.assertEqual(8, sum(should_use_renewal(index, 0.80) for index in range(10)))

    def test_summary_contains_renewal_medians_and_failure_rate(self):
        rows = []
        for repeat_index in (1, 2):
            rows.append({
                "run_id": "run_test",
                "backend": "redis",
                "operation": "verify",
                "concurrency": 800,
                "repeat_index": repeat_index,
                "phase": "formal",
                "qps": 3000 + repeat_index,
                "avg_ms": 10,
                "p50_ms": 8,
                "p95_ms": 15,
                "p99_ms": 20,
                "error_rate": 0,
                "renewal_requests": 800,
                "renewal_success_requests": 792,
                "renewal_failed_requests": 8,
                "renewal_rate": 0.80,
                "renewal_p99_ms": 25 + repeat_index,
            })

        result = summarize("run_test", rows, 2)

        self.assertEqual(len(result), 1)
        self.assertEqual(result[0]["renewal_requests_median"], 800.0)
        self.assertEqual(result[0]["renewal_success_requests_median"], 792.0)
        self.assertEqual(result[0]["renewal_rate_median"], 0.8)
        self.assertEqual(result[0]["renewal_success_rate_median"], 0.99)
        self.assertEqual(result[0]["renewal_failure_rate_max"], 0.01)


if __name__ == "__main__":
    unittest.main()
