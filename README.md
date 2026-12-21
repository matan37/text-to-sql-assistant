[![CI](https://github.com/matan37/text-to-sql-assistant/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/matan37/text-to-sql-assistant/actions/workflows/ci.yml)

# Text-to-SQL Assistant

Ask a question about a database **in Turkish or English**. The assistant writes a PostgreSQL query,
runs it safely and shows the result as a table. The model runs locally with
[Ollama](https://ollama.com), so no data leaves your machine.

**Java 21 · Spring Boot · PostgreSQL 16 · Ollama · Docker Compose**

![A question, the generated SQL and the result table](docs/soru-cevap.png)

Requests to change data are refused:

![The refusal message for a request to delete all users](docs/ret-mesaji.png)

## Quick start

With Docker installed:

```bash
docker compose up
```

Open <http://localhost:8080>. The first start downloads the model (about 4.7 GB).

Try `Her kategoride kaç ürün var?` (How many products are in each category?) or
`Which 5 users spent the most?`

## How it works

```mermaid
flowchart TD
    Q[Question] --> P[Prompt: schema + examples + question]
    P --> L[LLM]
    L --> V{SQL check}
    V -- valid SELECT --> E[Add LIMIT, run read-only]
    V -- security violation --> X[Refuse: read-only assistant]
    V -- syntax error --> R{Retries left?}
    E -- error --> R
    E -- result --> T[Table]
    R -- yes, send the error back --> L
    R -- no --> F[Error message]
```

- **Schema:** Read from the database, including comments, foreign keys and the values of text columns
  with few distinct values, such as order statuses.
- **Retry:** Syntax and PostgreSQL errors go back to the model, at most twice.
- **Refusal:** Write requests are never retried, because a "repaired" query could run but answer a
  different question. The model is also told to answer them with `REFUSE_WRITE`, but the protection
  does not rely on that.
- **Sample data:** A synthetic Turkish e-commerce shop with 500 users, 200 products and 5,000 orders.

## Security

SQL written by the model is not trusted:

| Layer | What it does |
|---|---|
| `SqlValidator` | Allows only a single `SELECT`, without row locks or system tables |
| `LimitEnforcer` | Caps every query at 1000 rows |
| `QueryExecutor` | Read-only transaction, 5-second timeout, always rolled back |
| Database role | `SELECT` on five tables only, with its own timeout |

`DatabaseSecurityTest` bypasses the validator to check that the database role blocks writes on its own.

**Limitations:** There is no login or rate limiting, so the port is only opened on `127.0.0.1`. The
passwords in `.env.example` are for the demo. With real data, also restrict columns that hold personal
information.

## Accuracy

`qwen2.5-coder:7b` answered **44 of 50 questions correctly (88%)**, at 6.5 s per question on a CPU
(Intel i5-11400H). See the [full report](eval/results/ollama-qwen2.5-coder-7b_20261221-115915.md).

| Easy | Medium | Hard | Turkish | English |
|---|---|---|---|---|
| 16/16 (100%) | 19/20 (95%) | 9/14 (64%) | 22/25 (88%) | 22/25 (88%) |

Without retries the score would be 41/50 (82%): three answers were only right after the model saw the
error message.

This is a single run on a small sample (95% confidence interval roughly 76%-94%). The questions, prompt
and database were made together for this project, so the score does not predict performance on a real
company database.

### Error analysis

All six wrong answers run without an error but return the wrong result. Retries cannot catch them, and
the user cannot tell from the interface.

| Mistake | Question | What the model did |
|---|---|---|
| Wrong grouping level | #28 Average number of units per order | Averaged per line item instead of per order |
| | #42 Average spending per user, by city | Averaged per order instead of per user |
| | #43 Users who bought from at least 8 categories | Grouped by order instead of by user, so the result is empty |
| Reversed direction | #47 Ordered in the first quarter but not in the second | Swapped the two quarters |
| | #50 Change in order count from the previous month | Subtracted this month from the previous one |
| Missing condition | #39 Monthly total of delivered orders | Left out `status = 'delivered'` and added a year column |

Five are hard questions and #28 is medium. Turkish and English have three mistakes each, so the logical
steps seem to matter more than the language, but six examples are too few to be sure.

### Running the evaluation

```bash
./scripts/eval.sh                                # Linux / macOS
.\scripts\eval.ps1                               # Windows
./scripts/eval.sh --eval.limit=10                # first 10 questions only
LLM_MODEL=qwen2.5-coder:1.5b ./scripts/eval.sh   # another model
```

Each question in [`eval/questions.json`](eval/questions.json) has a reference query. The **results** are
compared, not the SQL text:

- Column names and column order are ignored. Row order only counts if the reference has an `ORDER BY`.
- Numbers are rounded to two decimals.
- Missing or extra rows or columns count as wrong, and so does no answer.
- A wrong query can still match by chance on this data.

## Choosing a model

Copy `.env.example` to `.env`, set `LLM_MODEL` and run `docker compose up` again.

| | Small: `qwen2.5-coder:1.5b` | Large: `qwen2.5-coder:7b` (default) |
|---|---|---|
| Download | about 1 GB | about 4.7 GB |
| Memory (roughly) | 2-3 GB | 6-8 GB |
| Good for | No GPU or little memory, quick trials | A GPU or 16 GB of memory |
| Expectation (not measured) | Faster, more mistakes in joins and sub-queries | Slower, more reliable on complex questions |

For an NVIDIA GPU, uncomment the matching section in `docker-compose.yml`.

### Switching the provider

Any server with an OpenAI-compatible API works, such as OpenAI, LM Studio or vLLM. The Compose file is
set up for Ollama, so [run the application directly](#development) with these variables:

```bash
LLM_PROVIDER=openai-compatible
LLM_BASE_URL=http://localhost:1234/v1
LLM_MODEL=model-name
LLM_API_KEY=your-key
```

An external provider receives your questions and the database schema. To support another API, implement
`LlmClient`.

## Development

Needs Java 21 and Maven. The tests start an embedded PostgreSQL and need neither Docker nor a model:

```bash
mvn verify
```

To run without Docker, you need a PostgreSQL 16 database named `shop`, an `app_owner` user that can
create roles, and a running Ollama. Settings are in
[`application.yml`](src/main/resources/application.yml).

```bash
mvn spring-boot:run
```

| Package | Contents |
|---|---|
| `llm` | `LlmClient` and its Ollama and OpenAI-compatible implementations |
| `schema` | Schema description for the prompt |
| `sql` | SQL extraction, validation, `LIMIT`, execution |
| `ask` | Prompt and retry loop |
| `api` | `POST /api/ask`, `GET /api/schema` |
| `eval` | Evaluation and report |

## License

[MIT](LICENSE)
