# android/shared/

Code that every app uses. All real logic lives here. The apps in `../apps/` are thin shells that
launch screens from these modules.

| Module | What goes in it | Must not contain |
|---|---|---|
| [`core/`](core) | Maths: model types, gate, measure, filter, fit. Pure Kotlin. | Any Android import |
| [`tracking/`](tracking) | CameraX frames to MediaPipe to `FrameSample`, the face model, the mesh overlay | Screens, measurement maths |
| [`feature-measure/`](feature-measure) | PD measurement screens and their UI state | Maths (goes in `core`) |
| [`feature-tryon/`](feature-tryon) | Try-on screens, sprite drawing, catalogue client | Maths (goes in `core`) |

Dependencies point one way only: `feature-*` -> `tracking` -> `core`. A shared module never depends
on anything in `apps/`. See [`../README.md`](../README.md) for the full rules.
