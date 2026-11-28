"""Tests for imdb-ratings.py's parse and its POSTs (python3 -I worker/home-server/test_imdb_ratings.py; tools/check.sh
runs it). Nothing is downloaded or posted."""
import gzip
import importlib.util
import json
import os
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location('imdb_ratings', os.path.join(HERE, 'imdb-ratings.py'))
ir = importlib.util.module_from_spec(spec)
spec.loader.exec_module(ir)


class Parse(unittest.TestCase):
    def test_series_worth_it(self):
        ratings = [('tt0903747', '9.5', 2000000), ('tt0000011', '9.0', 50), ('tt0000012', '8.6', 50), ('tt10000013', '10.0', 9),
                   ('tt0000014', '7.9', 5), ('tt0000005', '9.9', 999), ('tt0000051', '9.0', 5), ('tt0000052', '9.0', 5),
                   ('tt0000053', '9.0', 5), ('tt0000006', '8.0', 5000), ('tt0000061', '8.0', 5)]
        episodes = [('tt0000011', 'tt0903747', '1', '1'), ('tt0000012', 'tt0903747', '1', '3'), ('tt10000013', 'tt0903747', '2', '1'),
                    ('tt0000014', 'tt0903747', '0', '1'), ('tt0000014', 'tt0903747', '\\N', '\\N'), ('tt0000099', 'tt0903747', '2', '2'),
                    ('tt0000014', 'tt0903747', '1', '5000')]
        episodes += [(f'tt000005{n}', 'tt0000005', '1', str(n)) for n in (1, 2, 3)]  # 999 votes
        episodes.append(('tt0000061', 'tt0000006', '1', '1'))  # one rated episode
        with tempfile.TemporaryDirectory() as d:
            for name, rows in ((ir.RATINGS, ratings), (ir.EPISODES, episodes)):
                with gzip.open(os.path.join(d, name), 'wt', encoding='utf-8') as f:
                    f.write('header\n' + ''.join('\t'.join(map(str, r)) + '\n' for r in rows))
            self.assertEqual(ir.series_rows(d), {'tt0903747': [[1, [90, 0, 86]], [2, [100]]]})

    def test_chunks(self):
        many = {f'tt{n:07d}': [[1, [80] * 10]] for n in range(250)}
        self.assertEqual([len(c) for c in ir.chunks(many)], [100, 100, 50])
        big = {f'tt{n:07d}': [[1, [80] * 2000]] for n in range(50)}
        bodies = [json.dumps({'series': c}, separators=(',', ':')) for c in ir.chunks(big)]
        self.assertTrue(len(bodies) > 1 and all(len(b) < 120000 for b in bodies))
        self.assertEqual(list(ir.chunks({})), [])


if __name__ == '__main__':
    unittest.main()
