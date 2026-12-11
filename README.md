# pet-adoption-matcher

[![CI](https://github.com/alelima/pet-adoption-matcher/actions/workflows/ci.yml/badge.svg)](https://github.com/alelima/pet-adoption-matcher/actions/workflows/ci.yml)

Projeto de estudo de **sistemas multi-agentes com LLMs**, com um tema beneficente: apoiar abrigos de animais na triagem de candidaturas de adoção.

> **Todos os dados deste repositório são fictícios**: fichas de animais, adotantes, personas, endereços e telefones.

## A ideia

Já existem vários apps de "Tinder para adoção", em que o match é do humano com uma foto bonita. Os abrigos trabalham ao contrário: comportamentalistas analisam cada candidatura e pré-selecionam as famílias que combinam com as necessidades e a personalidade do animal. Essa triagem é manual e cara.

Este projeto é uma ferramenta de **apoio à decisão** para o abrigo:

- faz o match **nos dois sentidos**: o lar atende às necessidades do animal, e o animal atende às expectativas do adotante;
- entrega um resumo justificado, com as perguntas que o abrigo ainda precisa fazer;
- **a decisão final é sempre humana.**

## Arquitetura

```
                    ┌──────────────── ENTREVISTA ────────────────┐
 adotante ─▶ guardrail de dados pessoais ─▶ transcrição ─▶ Entrevistador
                    └── repete até cobrir 9 assuntos (teto: 12 turnos) ──┘
                                         │
                                         ▼
                    Extrator de adotante ─▶ AdopterProfile ─▶ confirmação humana

 ficha (FR/EN) ─▶ Extrator de fichas ─▶ AnimalProfile ─┐
                                                        ├─▶ Regras eliminatórias (código)
                             AdopterProfile ────────────┘            │
                                                                     ▼
                                     Matcher ⇄ Revisor (teto: 2 revisões)
                                                                     │
                                                                     ▼
                                              MatchResult + alertas para o humano
```

| Agente | Entrada | Saída |
|---|---|---|
| Extrator de fichas | ficha do animal em texto livre (FR/EN) | `AnimalProfile` com citações da ficha |
| Entrevistador | transcrição até o momento | próxima pergunta + assuntos já cobertos |
| Extrator de adotante | transcrição da entrevista | `AdopterProfile` com citações da transcrição |
| Matcher | os dois perfis (e, se houver, a crítica do Revisor) | avaliação nos dois sentidos, com nota e justificativa |
| Revisor | fontes originais + perfis + avaliação | lista de problemas, por tipo e gravidade |

## Princípios de design

1. **Nem tudo é agente.** Fatos comparáveis ("não aceita cães" contra "tem um cão") são verificados por código determinístico e testado. O LLM só entra onde há julgamento.
2. **Contratos tipados entre agentes.** Records Java geram o JSON Schema enviado ao modelo, com saída estruturada nativa. Os estágios trocam arquivos JSON que podem ser inspecionados e corrigidos à mão.
3. **"Não sei" é uma resposta válida.** `Compat` (`YES`/`NO`/`UNKNOWN`) e `Limit` (`LIMITED`/`UNLIMITED`/`UNKNOWN`) impedem que o modelo invente valores. Um campo desconhecido nunca elimina um par: vira uma pergunta para o abrigo.
4. **Agentes sem memória, contexto explícito.** O orquestrador monta o contexto de cada chamada (a transcrição, ou a avaliação anterior mais a crítica). Nada fica escondido num histórico de conversa.
5. **O LLM observa, o código decide.** O Revisor aponta problemas; o código decide se o trabalho volta ao Matcher ou vai para o humano, com um teto de revisões.
6. **Guardrails determinísticos nas fronteiras.** Dados pessoais são removidos antes de chegar ao modelo. Toda citação de um extrator é conferida contra a fonte.

## Como rodar

Requisitos: JDK 25+, Maven, e [Ollama](https://ollama.com) com os modelos `qwen3.8` e `llama3.1:8b`.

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

| Comando | O que faz |
|---|---|
| `extract [--force]` | `data/animals/raw/*.txt` → `data/animals/profiles/*.json` |
| `match <adotante>` | ranking em `data/results/<adotante>.json` |
| `interview <id>` | entrevista no terminal → `data/adopters/<id>.json` |
| `interview <id> --simulate <persona>` | entrevista com um adotante simulado por LLM (para testes) |

Para usar a API da Anthropic em vez do Ollama, faça login com `ant auth login` (ou defina `ANTHROPIC_API_KEY`) e acrescente `--spring.profiles.active=anthropic`. Configure antes um limite de gasto na sua conta.

## Testes

```bash
mvn test
```

Os testes não usam LLM: são determinísticos, gratuitos e rápidos. Eles cobrem as regras eliminatórias, o loop de crítica (com agentes roteirizados), o guardrail de dados pessoais e a verificação de citações.

## Stack

Java 25 · Spring Boot 4 · Spring AI 2.1 · Ollama (local) ou API da Anthropic · Jackson 3 · JUnit 5

## Status

- **Fase 1** ✅ Extrator de fichas + Matcher, por linha de comando
- **Fase 2** ✅ Entrevistador + Revisor, loop de crítica, guardrails
- **Fase 3** ⏳ Relator, observabilidade (traces, tokens e custo por execução), testes de qualidade com casos conhecidos, interface simples

## Licença

[MIT](LICENSE)
