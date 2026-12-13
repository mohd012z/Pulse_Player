import base64
import json
import unittest
from sign_preview import resolve, FIELDS, BUNDLE


class SigningConfigTest(unittest.TestCase):
    def setUp(self):
        self.values = dict(zip(FIELDS, (base64.b64encode(b"x"*128).decode(),
            "test-store", "test-key", "pulseplayer", "a"*64)))

    def test_bundle_and_legacy_are_equivalent(self):
        self.assertEqual(resolve({BUNDLE: json.dumps(self.values)}), resolve(self.values))

    def test_missing_or_invalid_configuration(self):
        for raw in ("{}", "null", "{bad", json.dumps({**self.values, FIELDS[0]: "!"}),
                    json.dumps({**self.values, FIELDS[4]: "abc"}),
                    json.dumps({**self.values, FIELDS[1]: "bad\nvalue"})):
            with self.subTest(raw=raw), self.assertRaises(ValueError):
                resolve({BUNDLE: raw})
        with self.assertRaises(ValueError):
            resolve({})

    def test_legacy_conflicts_are_blocked(self):
        with self.assertRaises(ValueError):
            resolve({BUNDLE: json.dumps(self.values), FIELDS[4]: "b"*64})
        self.assertEqual(resolve({BUNDLE: json.dumps(self.values), FIELDS[4]: "A"*64})[0], self.values)

    def test_duplicate_fields_and_size_limits(self):
        raw = json.dumps(self.values)[:-1] + ', "PULSE_KEY_ALIAS":"other"}'
        with self.assertRaises(ValueError):
            resolve({BUNDLE: raw})
        with self.assertRaises(ValueError):
            resolve({BUNDLE: "x"*48001})


if __name__ == "__main__":
    unittest.main()
