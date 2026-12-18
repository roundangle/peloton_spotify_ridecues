# Presets

Each `.txt` file here is one workout. On the setup screen, both in the web app and in the Peloton tablet app, you pick a **Profile** (Intervals, Rolling Hills, …) and a **Length** (20 min, 30 min), and that workout loads into the script box. The tablet app bundles this folder when it's built, so rebuild and reinstall it to pick up preset changes.

## Adding a preset

1. Create a new `.txt` file in this folder, for example `tempo-20.txt`.
2. Add it to `presets.json` with the profile it belongs to:

   ```json
   { "profile": "Tempo", "file": "tempo-20.txt" }
   ```

Profiles appear in the order they first show up in `presets.json`. The length comes from the script itself (its total time, rounded to the minute), so a 25-minute file adds a "25 min" option. A length a profile doesn't come in is greyed out while that profile is selected.

## File format

The format is the same as the "Workout script" box on the setup screen:

```
# Tempo 20
4:00, 80, 30, Warm-up
12:00, 90-95, 42, Tempo
4:00, 75, 25, Cool-down
```

- Each line is one segment: time, cadence (rpm), resistance (0 to 100), label.
- Cadence and resistance can be ranges, such as `85-95`.
- Lines starting with `#` are ignored, so you can use them for a title or notes.
