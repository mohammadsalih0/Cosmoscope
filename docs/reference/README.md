# Python reference/validation scripts

Mirrors of the Kotlin HEALPix and tile-selection logic, used to validate the algorithms
(known base-pixel values, centre round-trips to order 5, parent/child nesting, the HiPS spec's
tile-size table, projection round-trip, tile-sampling coverage). Run: `python3 sel_ref.py`.
They are the oracle if the Kotlin port ever misbehaves, and a starting point for a Rust core.
