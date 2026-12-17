# pet-adoption-matcher

[![CI](https://github.com/alelima/pet-adoption-matcher/actions/workflows/ci.yml/badge.svg)](https://github.com/alelima/pet-adoption-matcher/actions/workflows/ci.yml)

A study project on **LLM multi-agent systems**, with a charitable theme: helping animal shelters screen adoption applications.

> **All data in this repository is fictional**: animal profiles, adopters, personas, addresses and phone numbers.

## The idea

There are already plenty of "Tinder for pet adoption" apps, where the match is between a human and a cute photo. Shelters work the other way around: behaviorists review each application and shortlist the families that fit the animal's needs and personality. That screening is manual and expensive.

This project is a **decision-support** tool for the shelter:

- it matches **in both directions**: does the home meet the animal's needs, and does the animal meet the adopter's expectations;
- it delivers a justified summary, including the questions the shelter still needs to ask;
- **the final decision is always human.**

> **Languages.** Animal profiles come in French or English, as shelters in Québec publish them. Instructions to the models are in English (what small models follow best, and fewer tokens). Everything the system writes, from the agents' justifications to the rules' dealbreakers and the interview questions, is in the language set by `petadoption.output-locale`: French (`fr-CA`) by default, since it is Québec's official language; `en` is also available.

## Architecture

```
                    ┌──────────────────── INTERVIEW ────────────────────┐
 adopter ─▶ personal-data guardrail ─▶ transcript ─▶ Interviewer
                    └─── repeats until 9 topics are covered (cap: 12 turns) ───┘
                                         │
                                         ▼
                    Adopter extractor ─▶ AdopterProfile ─▶ human confirmation

 animal profile (FR/EN) ─▶ Profile extractor ─▶ AnimalProfile ─┐
                                                                ├─▶ Hard-constraint rules (code)
                                  AdopterProfile ───────────────┘            │
                                                                             ▼
                                          Matcher ⇄ Reviewer (cap: 2 revisions)
                                                                             │
                                                                             ▼
                                                  MatchResult + flags for a human
```

| Agent | Input | Output |
|---|---|---|
| Profile extractor | free-text animal profile (FR/EN) | `AnimalProfile` with quotes from the source |
| Interviewer | the transcript so far | next question + topics already covered |
| Adopter extractor | interview transcript | `AdopterProfile` with quotes from the transcript |
| Matcher | both profiles (plus the Reviewer's critique, if any) | two-way assessment with scores and justification |
| Reviewer | original sources + profiles + assessment | list of issues, by type and severity |

## Design principles

1. **Not everything is an agent.** Comparable facts ("doesn't get along with dogs" vs. "has a dog") are checked by deterministic, tested code. The LLM is used only where judgment is needed.
2. **Typed contracts between agents.** Java records generate the JSON Schema sent to the model, using native structured output. Stages exchange JSON files that can be inspected and fixed by hand.
3. **"I don't know" is a valid answer.** `Compat` (`YES`/`NO`/`UNKNOWN`), `Limit` (`LIMITED`/`UNLIMITED`/`UNKNOWN`) and `ExperienceNeed` (`REQUIRED`/`PREFERRED`/`NOT_NEEDED`/`UNKNOWN`) keep the model from inventing values. Only a requirement rules out a pair; a preference becomes a question. An unknown field never rules out a pair: it becomes a question for the shelter.
4. **Stateless agents, explicit context.** The orchestrator builds the context of each call (the transcript, or the previous assessment plus the critique). Nothing is hidden in a conversation history.
5. **The LLM observes, the code decides.** The Reviewer points out issues; the code decides whether the work goes back to the Matcher or to a human, with a cap on revisions.
6. **Deterministic guardrails at the boundaries.** Personal data is removed before it reaches the model. Every quote from an extractor is checked against its source.

## Running it

Requirements: JDK 25+, Maven, and [Ollama](https://ollama.com) with the `qwen3.8` and `llama3.1:8b` models.

```bash
mvn -q package
```

```bash
java --enable-native-access=ALL-UNNAMED -jar target/pet-adoption-matcher-0.1.0-SNAPSHOT.jar extract
```

```bash
java --enable-native-access=ALL-UNNAMED -jar target/pet-adoption-matcher-0.1.0-SNAPSHOT.jar match claire
```

```bash
java --enable-native-access=ALL-UNNAMED -jar target/pet-adoption-matcher-0.1.0-SNAPSHOT.jar interview marc --simulate data/personas/marc.txt
```

| Command | What it does |
|---|---|
| `extract [--force]` | `data/animals/raw/*.txt` → `data/animals/profiles/*.json` |
| `match <adopter>` | ranking in `data/results/<adopter>.json` |
| `interview <id>` | interview in the terminal → `data/adopters/<id>.json` |
| `interview <id> --simulate <persona>` | interview with an LLM-simulated adopter (for testing) |

To use the Anthropic API instead of Ollama, sign in with `ant auth login` (or set `ANTHROPIC_API_KEY`) and add `--spring.profiles.active=anthropic`. Set a spending limit on your account first.

## Tests

```bash
mvn test
```

The tests don't call any LLM: they are deterministic, free and fast. They cover the hard-constraint rules, the critique loop (with scripted agents), the personal-data guardrail and the quote verification.

### Evals (against the real model)

```bash
mvn -Peval test                          # all evals (~20-30 s per extraction on an Apple M4)
mvn -Peval test -Dtest=AdopterExtractionEval   # one eval
mvn -Peval test -Deval.cases=perle,gus   # only some cases, while tuning a prompt
mvn -Peval test -Deval.repeat=3          # every case 3 times: how stable is each answer?
```

The extraction evals run the real extractors and compare their decision fields with hand-written expected values:

- **Animals**: every profile in `data/animals/raw`, expected values in `src/test/resources/eval/animals`.
- **Adopters**: fictional interview transcripts in `src/test/resources/eval/adopters` (`<id>.txt`, with `<id>.json` next to it). They follow the real interview path: personal-data filter, extraction, quote verification.

Each case has notes on the trap it tests (a number written in words, an age with no number, a niece who visits but doesn't live there, a pet that died last year...). Fields are graded in the form the decisions use: for example, current pets as the set of species. Reports go to `target/eval/<animal|adopter>-extraction-report.md`.

Errors are graded by their consequence:

- **MISSED**: UNKNOWN where the profile states a value. Safe against unfair exclusion: UNKNOWN never rules out a pair; it becomes a question for the shelter. But a missed dealbreaker can let a pair through that should never match, which is what the next eval checks.
- **WRONG**: a different value, or one invented where the profile is silent. On a dealbreaker field (`@EvidenceRequired`), the eval fails. On other fields, it is reported.
- **Unquoted dealbreaker**: a dealbreaker field states a value with no verified quote. The value may be right, but nobody can audit it: the eval fails.

The report also shows how stable each field is across runs, the quotes per run, and output tokens and seconds per call (read from the telemetry log lines).

The **never-match eval** (`NeverMatchEval`) runs end to end from the sources: both extractors, then the rules. Its pairs are in `src/test/resources/eval/pairs.json`:

- **Never-match pairs**, each ruled out by exactly **one** rule on the expected profiles. A pair ruled out three times over would hide a missed value; with a single reason, one UNKNOWN is enough to send it to the shelter as eligible. Every rule has at least one such pair. A pair that comes out eligible (**LEAKED**) fails the eval.
- **Eligible pairs**, which must not be ruled out. A family excluded on an invented value (**UNFAIRLY_EXCLUDED**) fails the eval too.

It never calls the Matcher: a ruled-out pair doesn't reach it. Report: `target/eval/never-match-report.md`.

Evals need Ollama and are excluded from `mvn verify` and CI. Even at temperature 0, a model can answer differently across runs, so one passing run is a sample, not proof: a dangerous error fails the eval even if it happens in only one of the runs.

## Stack

Java 25 · Spring Boot 4 · Spring AI 2.1 · Ollama (local) or the Anthropic API · Jackson 3 · JUnit 5

## Status

- **Phase 1** ✅ Profile extractor + Matcher, from the command line
- **Phase 2** ✅ Interviewer + Reviewer, critique loop, guardrails
- **Phase 3** ⏳ Extraction evals with repeated runs ✅, end-to-end "never match" pairs ✅; next: other model providers, observability (traces, tokens and cost per run), Reporter, a simple UI

## License

[MIT](LICENSE)
