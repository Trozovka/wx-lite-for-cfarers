from tiles import all_tiles, tile_for_position


def test_thirty_tiles_with_the_band_north_of_60():
    ids = [t["id"] for t in all_tiles()]
    assert len(ids) == 30
    # the 24 tiles every app version knows are all still there, with the same names and bounds
    for lat in (-60, -30, 0, 30):
        for lon in (-180, -120, -60, 0, 60, 120):
            assert f"lat{lat}_lon{lon}" in ids
    north = [t for t in all_tiles() if t["bottom_lat"] == 60]
    assert len(north) == 6 and all(t["top_lat"] == 90 for t in north)


def test_positions_north_of_60():
    assert tile_for_position(63.0, -20.0) == "lat60_lon-60"   # Iceland
    assert tile_for_position(64.0, 21.0) == "lat60_lon0"      # Gulf of Bothnia
    assert tile_for_position(61.0, -147.0) == "lat60_lon-180"  # Valdez, Alaska
    assert tile_for_position(59.99, 179.99) == "lat30_lon120"
    assert tile_for_position(-60.01, 0.0) is None
