# Chat evals

A fixed set of questions about a generated workbook, scored against answers computed from the same
rows. Run it against a started instance:

```bash
pip install openpyxl
python chat_eval.py http://localhost:8080 admin PASSWORD result.json
```

## Results

`gemma4:12b` on a 12 GB card, temperature 0, 12 questions.

| build | right | total time |
|---|---|---|
| before the SQL tools | 9 / 12 | 27 s |
| with `GET_SCHEMA` and `RUN_SQL` | 11 / 12 | 27 s |

The one question still missed: the model answers "which rep sold the most units" with a row lookup
instead of a sum. Twelve questions on one model show a direction, not a measurement.
