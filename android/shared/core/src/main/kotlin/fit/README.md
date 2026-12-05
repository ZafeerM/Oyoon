# fit/

Fit scoring and ranking, using the tolerances in `contracts/tolerance-bands.json`.

- `Fit.kt`: `fitFrame` rates the `pd` and `width` checks of one frame; `overall` is the worst
  rated check. Placeholder or missing bands give no rating (null). `rankFrames` sorts best fit
  first.
