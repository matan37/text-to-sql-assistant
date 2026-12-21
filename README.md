[![CI](https://github.com/matan37/text-to-sql-assistant/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/matan37/text-to-sql-assistant/actions/workflows/ci.yml)

# Text-to-SQL Assistant

Ask a question about a database **in Turkish or English**. The assistant turns it into a PostgreSQL
query, runs the query safely and shows the result as a table. The language model runs locally with
[Ollama](https://ollama.com), so no data leaves your machine.

**Java 21 · Spring Boot · PostgreSQL 16 · Ollama · Docker Compose**

The screenshots show an earlier version with a Turkish interface; it is now in English. Here the
question is "How many orders were cancelled?":

![A Turkish question, the generated SQL and the result table](docs/soru-cevap.png)

Requests to change data are refused. Here the user asks to "delete all users", and the answer is
"This assistant can only read data.":

![The refusal message for a request to delete all users](docs/ret-mesaji.png)

## Quick start

All you need is Docker with Compose:

```bash
docker compose up
```

Then open <http://localhost:8080>. The first start downloads the model (about 4.7 GB for the
default), which can take a while. Later starts skip the download.

Example questions: `Her kategoride kaç ürün var?` (How many products are in each category?),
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

- **Schema:** Not written by hand. Tables, comments, foreign keys and the values of text columns with
  few distinct values (such as cities and order statuses) are read from the database.
- **Retry:** If the query has a syntax error or PostgreSQL reports an error, the message goes back to
  the model, which gets up to 2 more attempts. Failed attempts are visible in the interface.
- **Refusal:** Requests to change data are never retried. A retry could produce a query that runs
  but has nothing to do with the request, which would mislead the user. A refusal is triggered in two
  ways: the SQL check catches statements such as `DELETE`, `UPDATE`, `DROP` and `INSERT`, and the model
  is told to answer such requests with `REFUSE_WRITE` instead of SQL. The second depends on the model
  following instructions; the first is what actually protects the data.
- **Sample data:** A fully synthetic e-commerce database with 500 users, 10 categories, 200 products,
  5,000 orders and their line items. City, category and product names are in Turkish.

## Security

SQL written by the model is not trusted. There are several layers:

| Layer | What it does |
|---|---|
| `SqlValidator` | Rejects everything except a single `SELECT`, as well as row locks and system tables |
| `LimitEnforcer` | Adds a `LIMIT` when there is none and lowers it when it is above 1000 |
| `QueryExecutor` | Read-only transaction, 5-second timeout, rollback after every query |
| Database role | `SELECT` on five tables only, with its own `statement_timeout` |

`DatabaseSecurityTest` deliberately bypasses the validator to check that the database role blocks
writes on its own.

**Limitations:** There is no login and no rate limiting, so the port is only opened on `127.0.0.1`.
The passwords in `.env.example` are for the demo. The role can read all data in the five tables; with
real data, access to columns with personal information should be restricted further.

## Choosing a model

The model is set with the `LLM_MODEL` environment variable. Copy `.env.example` to `.env`, edit it and
run `docker compose up` again. A new model is downloaded automatically.

| | Small: `qwen2.5-coder:1.5b` | Large: `qwen2.5-coder:7b` (default) |
|---|---|---|
| Download size | about 1 GB | about 4.7 GB |
| Memory needed (roughly) | 2-3 GB | 6-8 GB |
| Good for | Machines without a GPU or with little memory, quick trials | Machines with a GPU or 16 GB of memory |
| Expectation | Faster, more mistakes in joins and sub-queries | Slower, more reliable on complex questions |

The "Expectation" row is a general assumption, not something measured in this project. To compare the
models on your own machine, run the evaluation below with both. To use an NVIDIA GPU, uncomment the
matching section in `docker-compose.yml`.

### Switching the provider

`LLM_PROVIDER=openai-compatible` works with any server that speaks the OpenAI API, such as OpenAI,
LM Studio or vLLM. The Compose file is set up for Ollama, so this option applies when you run the
application directly (see [Development](#development)). It needs these environment variables:

```bash
LLM_PROVIDER=openai-compatible
LLM_BASE_URL=http://localhost:1234/v1
LLM_MODEL=model-name
LLM_API_KEY=your-key
```

Supporting another API takes one class that implements the `LlmClient` interface. With an external
provider, questions and the database schema are sent to that provider.

## Accuracy

`qwen2.5-coder:7b` answered **44 of 50 questions correctly (88%)**.

| Model | Hardware | Accuracy | Correct on first attempt | Time per question | Report |
|---|---|---|---|---|---|
| `qwen2.5-coder:7b` | Intel i5-11400H, CPU only | **44/50 (88%)** | 41/50 (82%) | 6.5 s | [2026-12-21](eval/results/ollama-qwen2.5-coder-7b_20261221-115915.md) |

| Difficulty | Accuracy | | Language | Accuracy |
|---|---|---|---|---|
| Easy | 16/16 (100%) | | Turkish | 22/25 (88%) |
| Medium | 19/20 (95%) | | English | 22/25 (88%) |
| Hard | 9/14 (64%) | | | |

**What retries add:** For three questions the first query failed, and the model got it right after
seeing the error message. Retries raised the result from 41 to 44 (82% to 88%).

The result comes from a single full run. 50 questions is a small sample: the 95% confidence interval
is roughly 76%-94%. Every wrong answer is listed in the linked report.

### Error analysis

All six wrong answers are queries that run without an error but return the wrong result. Since
PostgreSQL reports no error, retries cannot catch them, and the user cannot tell from the interface
that the answer is wrong. Five are hard questions and one (#28) is medium.

**1. Grouping at the wrong level (#28, #42, #43).** The question needs a two-step calculation; the
model skips the intermediate step or groups by the wrong thing.

| Question | Expected | What the model did |
|---|---|---|
| #28 Average number of units per order | Sum the quantities of each order, then average the sums | `AVG(quantity)`: the average per line item, not per order |
| #42 Average spending per user, by city | Sum each user's orders, then average the sums per city | `AVG(o.total_amount)`: the average per order, not per user, although the question spells out both steps |
| #43 Number of users who bought from at least 8 categories | Group by user, then count the users | `GROUP BY orders.id`: grouped by order. An order has at most 4 line items in this data, so the result is empty |

**2. Reversed direction (#47, #50).** The structure of the query is right, but the logic is backwards.

| Question | Expected | What the model did |
|---|---|---|
| #47 Users who ordered in the first quarter but not in the second | `EXISTS` for the first quarter, `NOT EXISTS` for the second | Swapped them: counts users who ordered in the second quarter but not in the first |
| #50 Change in order count from the previous month | This month − previous month | Previous month − this month, so increases show up as decreases and vice versa |

**3. Missing condition (#39).** The question asks for the monthly total of delivered orders. The
model's query has no `status = 'delivered'` condition, so it adds up all orders, including cancelled
and returned ones. It also returns a year column nobody asked for. The strict metric is therefore not
the only reason this answer counts as wrong: the totals would be wrong without the extra column too.

Turkish and English have the same number of mistakes (3 each). The mistakes seem to depend on the
logical steps a question needs rather than on its language, but six examples are too few to be sure.

### Running the evaluation

```bash
./scripts/eval.sh                                # Linux / macOS
.\scripts\eval.ps1                               # Windows
./scripts/eval.sh --eval.limit=10                # first 10 questions only
LLM_MODEL=qwen2.5-coder:1.5b ./scripts/eval.sh   # another model
```

### How accuracy is measured

[`eval/questions.json`](eval/questions.json) has 50 questions: 25 in Turkish and 25 in English; 16
easy, 20 medium and 14 hard. Each has a reference query written in advance. The evaluation compares
the **results** of the queries, not their SQL text:

- Column names and column order do not matter.
- Row order does not matter, unless the reference query has an `ORDER BY`.
- Numbers are rounded to two decimals before they are compared.
- Missing or extra columns or rows count as wrong.
- Questions the model does not answer count as wrong and are listed separately in the report.

### Reading the results

- The metric is strict: a query that returns the right answer plus an extra column counts as wrong.
- The opposite can happen too: a wrong query may return the right result on this data by chance.
- The questions, the prompt and the database were made together for this project, and the database is
  small and tidy. The score does not predict performance on a real company database.

## Development

You need Java 21 and Maven. The tests start an embedded PostgreSQL and need neither Docker nor a model:

```bash
mvn verify
```

To run the application without Docker, you need a PostgreSQL 16 database named `shop`, an `app_owner`
user that can create roles, and a running Ollama. The connection settings are environment variables,
listed in [`application.yml`](src/main/resources/application.yml):

```bash
mvn spring-boot:run
```

| Package | Contents |
|---|---|
| `llm` | `LlmClient` interface, Ollama and OpenAI-compatible clients |
| `schema` | Reads the schema from the database and summarises it for the prompt |
| `sql` | SQL extraction, validation, `LIMIT`, execution |
| `ask` | Prompt and retry loop |
| `api` | `POST /api/ask`, `GET /api/schema` |
| `eval` | Evaluation, result comparison, report |
