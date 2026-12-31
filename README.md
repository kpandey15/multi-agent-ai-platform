# Multi-Agent AI Platform

A ChatGPT-style assistant in Java. A router reads each question, picks the right specialist agent, and streams the reply as it is written. Runs entirely on your machine with a local model, so it needs no paid API key.

```mermaid
flowchart LR
  UI[React UI :3000] --> GW[Gateway :8080]
  GW --> CS[Chat service :8081]
  CS --> DB[(MongoDB)]
  CS --> AS[Agent service :8082]
  AS --> R{Router}
  R --> A1[Chat agent]
  R --> A2[Coding agent]
  R --> A3[Writing agent]
  A1 & A2 & A3 --> LLM[Ollama]
```

| Service | Responsibility | Built with |
|---|---|---|
| `gateway` | Single entry point; rejects requests without a valid login token | Spring Cloud Gateway, Spring Security |
| `chat-service` | Accounts, login, conversations and message history | Spring MVC, MongoDB, JWT |
| `agent-service` | Chooses an agent and streams its answer | Spring AI, LangGraph4j, WebFlux |
| `frontend` | Login and chat screens | React, TypeScript, Vite |

## Run it

Needs Docker with about 6 GB of memory. The first start downloads the model (about 2 GB).

```bash
cp .env.example .env
echo "JWT_SECRET=$(openssl rand -hex 32)" >> .env
docker compose up --build
```

Open http://localhost:3000. To check the whole system from the command line, run `./scripts/smoke-test.sh`.

## Develop

```bash
mvn verify                                  # backend build and tests (Java 21)
cd frontend && npm install && npm run dev   # UI with hot reload; expects the gateway on :8080
```

## Roadmap

- Web search agent
- Document upload and question answering (RAG with Qdrant)
- Kafka for document processing, with retries
- Evaluation set for routing accuracy; latency and token tracking per agent
- Fallback to a second model
