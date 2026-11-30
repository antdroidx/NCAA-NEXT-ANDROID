import importlib.util
from pathlib import Path
import tempfile
import unittest

spec = importlib.util.spec_from_file_location('iso_audit', Path(__file__).resolve().parents[1] / 'scripts/audit_next_iso.py')
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)


def both(n):
    return n.to_bytes(4, 'little') + n.to_bytes(4, 'big')


def record(name, lba, size, flags=0):
    name = name.encode('ascii')
    row = bytearray(33 + len(name) + (len(name) % 2 == 0))
    row[0] = len(row); row[2:10] = both(lba); row[10:18] = both(size)
    row[25] = flags; row[32] = len(name); row[33:33 + len(name)] = name
    return row


class IsoAuditTest(unittest.TestCase):
    def fixture(self):
        data = bytearray(22 * 2048)
        pvd = bytearray(2048); pvd[:7] = b'\x01CD001\x01'
        pvd[40:72] = b'TEST'.ljust(32); pvd[80:88] = both(22)
        pvd[128:132] = b'\x00\x08\x08\x00'
        pvd[156:190] = record('\x00', 20, 2048, 2)
        data[16 * 2048:17 * 2048] = pvd
        data[17 * 2048:17 * 2048 + 7] = b'\xffCD001\x01'
        rows = record('SYSTEM.CNF;1', 21, 4) + record('SLUS_212.14;1', 21, 4)
        data[20 * 2048:20 * 2048 + len(rows)] = rows
        data[21 * 2048:21 * 2048 + 4] = b'test'
        return data

    def inspect(self, data):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'fixture.iso'; path.write_bytes(data)
            return audit.inventory(path, True)

    def test_inventory_and_hash(self):
        result = self.inspect(self.fixture())
        self.assertTrue(result['has_ncaa_boot_files'])
        self.assertEqual(result['file_count'], 2)
        self.assertEqual(result['files']['SYSTEM.CNF']['sha256'], audit.hashlib.sha256(b'test').hexdigest())

    def test_reject_extent_outside_image(self):
        data = self.fixture(); data[20 * 2048 + 2:20 * 2048 + 10] = both(99)
        with self.assertRaises(ValueError): self.inspect(data)

    def test_rc4_cd_marker_and_logical_dvd_directory_length(self):
        data = self.fixture()
        self.assertEqual('CD', self.inspect(data)['rc4_detected_media'])
        logical = len(record('SYSTEM.CNF;1', 21, 4) + record('SLUS_212.14;1', 21, 4))
        data[16 * 2048 + 166:16 * 2048 + 174] = both(logical)
        result = self.inspect(data)
        self.assertEqual('DVD', result['rc4_detected_media'])
        self.assertEqual(logical, result['root_directory_bytes'])
        self.assertEqual(2, result['file_count'])

    def test_reject_endian_mismatch(self):
        data = self.fixture(); data[16 * 2048 + 87] = 1
        with self.assertRaises(ValueError): self.inspect(data)

    def test_reject_raw_sector_image(self):
        with self.assertRaises(ValueError): self.inspect(bytes(22 * 2048))

    def test_reject_directory_cycle(self):
        data = self.fixture(); rows = record('LOOP', 20, 2048, 2)
        data[20 * 2048:21 * 2048] = rows.ljust(2048, b'\x00')
        with self.assertRaises(ValueError): self.inspect(data)
