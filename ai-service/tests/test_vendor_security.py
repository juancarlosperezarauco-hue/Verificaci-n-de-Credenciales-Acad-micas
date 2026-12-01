"""Prove the scope of the pip vendoring advisory inside the actual runtime image."""
import importlib.metadata
import json
import os
from pathlib import Path
import unittest

import pip
from packaging.version import Version

class VendoredPackageSecurityTests(unittest.TestCase):
    @unittest.skipUnless(os.getenv('OCR_NATIVE_TEST')=='true','Requires the built runtime image')
    def test_setuptools_advisory_module_is_absent_from_pip_vendor_subset(self):
        vendor=Path(pip.__file__).parent/'_vendor'
        self.assertEqual('26.3',importlib.metadata.version('pip'))
        self.assertTrue((vendor/'pkg_resources'/'__init__.py').is_file())
        self.assertFalse((vendor/'setuptools').exists())
        self.assertFalse((vendor/'pkg_resources'/'package_index.py').exists())
        policy=(vendor/'README.rst').read_text().replace('`','')
        self.assertIn('setuptools is completely stripped to only keep pkg_resources',policy)
        bom=json.loads((vendor/'bom.cdx.json').read_text())
        package=next(item for item in bom['components'] if item['name']=='setuptools')
        self.assertEqual('70.3.0',package['version'])
        try:installed=importlib.metadata.version('setuptools')
        except importlib.metadata.PackageNotFoundError:installed=None
        if installed is not None:self.assertGreaterEqual(Version(installed),Version('78.1.1'))
        print('PIP_VENDOR_REVIEW '+json.dumps({'pip':'26.3','sbomSetuptools':'70.3.0',
            'independentSetuptools':installed,'shippedSubset':'pkg_resources',
            'vulnerablePackageIndexModulePresent':False,'advisory':'CVE-2025-47273',
            'disposition':'not-affected: vulnerable code absent; raw scan retained'}))

if __name__=='__main__':unittest.main()
