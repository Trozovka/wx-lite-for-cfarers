"""Runs every test in this folder without pytest: python backend/tests/run_all.py
(pytest works too, if it is installed)."""
import importlib
import os
import sys
import traceback

here = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, here)
passed = failed = 0
for name in sorted(f[:-3] for f in os.listdir(here) if f.startswith("test_") and f.endswith(".py")):
    module = importlib.import_module(name)
    for test in sorted(n for n in dir(module) if n.startswith("test_")):
        try:
            getattr(module, test)()
            passed += 1
        except Exception:
            failed += 1
            print(f"FAILED {name}.{test}")
            traceback.print_exc()
print(f"{passed} passed, {failed} failed")
sys.exit(1 if failed else 0)
