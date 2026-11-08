# v13 result: calibration failed; v12 retained

Received and unpacked `v13-results.zip`. Student B was selected using development
utility only (A 0.02192, B 0.02914, C 0.02435). All three selected epoch 1 and
stopped after epoch 7. B's selected development operating point accepted 72
requests with 91.7% precision and only 4.0% correct supported coverage.

Exported v13-b locally with TensorFlow 2.16.1 (2,750,424-byte LiteRT model).
Fixed a missing `DATA` import in the local calibration fingerprint guard, then
completed calibration on 1,164 calibration rows. No qualifying operating point
met the predeclared overall/action precision and sample-count minimums.

At the highest-precision threshold with at least 80 accepted requests and 40
actions (0.82), the candidate had:

| Metric | Calibration result |
|---|---:|
| Accepted requests | 138 |
| Whole-command precision | 76.8% |
| Action precision | 67.4% |
| Correct supported coverage | 19.4% |
| Wrong accepted actions | 29 |
| Proposals on unknown requests | 0 / 618 |
| Small-talk recall | 34.3% |

These are diagnostic calibration figures, not a fresh-test comparison with v12.
No threshold met the required 95% precision. Calibration stopped without writing
a bundle; the installed/shipped model remains v12. The 591-row test remains unused.

The v13 development objective favoured an early, highly abstaining checkpoint.
The attempt reduced unsupported proposals at the cost of useful command and
conversation recognition. It did not establish an improvement. The next recipe
needs to address checkpoint selection and training stability using development
only, while retaining the untouched final test and the calibration minimums.
Raw reports are under `runs/v13-{a,b,c}/`; B's threshold sweep is in
`runs/v13-b/calibration-failed.json`.
