# KnowBuddy — AI Knowledge Companion

**Upload your documents and spreadsheets, then ask questions, search by meaning, and study from them. Every answer is grounded in your own files and cites where it came from.**

![Java](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.2-6DB33F?logo=springboot&logoColor=white)
![React](https://img.shields.io/badge/React-18-61DAFB?logo=react&logoColor=black)
![OpenAI](https://img.shields.io/badge/OpenAI-GPT--4o-412991?logo=openai&logoColor=white)
![AstraDB](https://img.shields.io/badge/AstraDB-vector%20store-1B1B1B)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![License](https://img.shields.io/badge/license-MIT-blue)
![Status](https://img.shields.io/badge/version-1.0-success)

[Demo](#demo) · [Architecture](#architecture) · [Getting Started](#getting-started) · [API](#api-reference) · [How to Use](#standard-operating-procedures) · [Contributing](#contributing)

---

## Table of Contents

1. [Overview](#overview)
2. [Key Features](#key-features)
3. [Demo](#demo)
4. [Architecture](#architecture)
5. [Getting Started](#getting-started)
6. [Configuration Reference](#configuration-reference)
7. [API Reference](#api-reference)
8. [Standard Operating Procedures](#standard-operating-procedures)
9. [Troubleshooting](#troubleshooting)
10. [Limitations and Roadmap](#limitations-and-roadmap)
11. [Contributing](#contributing)
12. [Security](#security)
13. [License](#license)

---

## Overview

KnowBuddy is a retrieval-augmented generation (RAG) application for personal and team knowledge. You upload files, KnowBuddy parses and indexes them, and from then on you can:

- **Chat** with your files and get answers with source citations (file, page, or sheet and row range).
- **Search semantically**: find passages by meaning, not just keywords.
- **Generate** summaries, topic tags and study flashcards.

It handles both prose (PDF, Word, text, Markdown) and tables (CSV, Excel), and treats them differently, because a paragraph and a spreadsheet row need different handling to be searchable.

**How it works in 60 seconds**

1. A file is uploaded and stored. The API returns immediately.
2. A background worker parses it by format, splits it into chunks, converts each chunk to a vector with OpenAI embeddings, and stores the vectors in AstraDB.
3. At question time, the question is embedded, the most similar chunks are retrieved, and GPT-4o answers using only those chunks.
4. The answer streams to the browser together with the sources it used.

---

## Key Features

| Area | What you get |
|---|---|
| **Multi-source ingestion** | PDF, Word (`.docx`), TXT, Markdown, CSV/TSV, Excel (`.xlsx`, `.xlsm`, `.xls`). Multiple files can be uploaded at once, up to 50 MB each. |
| **Background processing** | Uploads return immediately. Status moves through `UPLOADING → PROCESSING → READY` (or `FAILED` with a readable reason) and the UI updates automatically. |
| **Format-aware indexing** | Prose is split by paragraph and sentence with overlap. Tables are split by whole rows, and each table also gets a *dataset profile* (row count, columns, min/max/mean/sum, common values). |
| **Grounded chat** | Streaming answers (Server-Sent Events), conversation history per session, optional scoping to a single document, and citations on every answer. |
| **Semantic search** | Vector similarity search across all files with adjustable result count and minimum similarity, grouped by document. |
| **Document intelligence** | One-click summary, auto-tags and flashcards (with difficulty levels and a flip-card study mode). |
| **Library management** | Search by name or tag, filter by status and type, download the original, delete. |

---

## Demo

### Video walkthrough

<!--
  How to add the video:
  1. Open any issue or pull request on this repository (you do not need to submit it).
  2. Drag your .mp4 into the comment box (GitHub allows up to 10 MB on free plans and 100 MB on
     paid plans; for larger videos use the YouTube option below). GitHub uploads it and gives you
     a URL that looks like https://github.com/user-attachments/assets/<id>.
  3. Paste that URL on its own line below, replacing the placeholder.
  Alternative: link a YouTube video with a thumbnail image:
  [![KnowBuddy demo](docs/screenshots/video-thumbnail.png)](https://youtu.be/<your-video-id>)
-->

https://github.com/sushantjadhav416/AI-Knowledge-Companion/blob/main/KnowBuddy%20%E2%80%93%20AI%20Knowledge%20Companion.mp4

*A 60-second tour: upload a PDF and a spreadsheet → watch them process → ask a question → open the cited sources → generate flashcards.*

### Screenshots

| | |
|---|---|
| **Library**: all files, status, type and tags<br>![Library](docs/screenshots/01-library.png) | **Multi-format upload** with per-file progress<br>![Upload](docs/screenshots/02-upload.png) |
| **Document detail**: summary and tags<br>![Document detail](docs/screenshots/03-document-detail.png) | **Flashcards**: flip-card study mode<br>![Flashcards](docs/screenshots/04-flashcards.png) |
| **Chat with citations** (document)<br>![Chat](docs/screenshots/05-chat-citations.png) | **Chat over a spreadsheet** (sheet and row citations)<br>![Chat with spreadsheet](docs/screenshots/06-chat-spreadsheet.png) |
| **Semantic search** with similarity scores<br>![Search](docs/screenshots/07-search.png) | **Settings** and connection test<br>![Settings](docs/screenshots/08-settings.png) |

---

## Architecture

### Design principles

- **Keep each store doing what it is good at.** Vectors live in a vector database; relational data (documents, chat, flashcards) lives in PostgreSQL.
- **Never make the user wait on slow work.** Parsing and embedding run in the background; the UI polls status.
- **Index by the shape of the data.** Pages for prose, rows plus a statistical profile for tables.
- **Answers must be traceable.** Every chunk carries metadata, so every answer can cite its sources.
- **Own the schema.** PostgreSQL is changed only through versioned Flyway migrations.

### System overview

```mermaid
flowchart LR
    U([User]) --> UI["React SPA<br/>MUI + TanStack Query"]
    UI -- "REST /api/v1 + SSE" --> API["Spring Boot API"]
    subgraph Backend["Spring Boot backend"]
        API --> DOC["Document module<br/>upload, parsers, status"]
        API --> CHAT["Chat module<br/>sessions, streaming"]
        API --> SRCH["Search module"]
        API --> INT["Intelligence module<br/>summary, tags, flashcards"]
        DOC --> ING["Ingestion pipeline<br/>chunk, embed, store"]
        CHAT --> RET["Retrieval service"]
        SRCH --> RET
    end
    ING --> OAI["OpenAI<br/>text-embedding-3-small"]
    RET --> OAI
    CHAT --> GPT["OpenAI GPT-4o"]
    INT --> GPT
    ING --> ASTRA[("AstraDB<br/>vector store")]
    RET --> ASTRA
    DOC --> FS[("Local disk<br/>uploaded files")]
    DOC --> PG[("PostgreSQL<br/>metadata, chat, flashcards")]
    CHAT --> PG
    INT --> PG
    ING --> PG
```

### Technology stack

| Layer | Technology |
|---|---|
| Frontend | React 18, Vite 5, Material UI 5, TanStack Query 5, React Router 6, Axios, react-dropzone, react-markdown |
| Backend | Java 17, Spring Boot 3.2, Spring Data JPA, Flyway, Lombok |
| AI orchestration | LangChain4j (OpenAI chat and embedding models, embedding store abstraction) |
| LLM / embeddings | OpenAI GPT-4o, `text-embedding-3-small` (1536 dimensions) |
| Vector store | DataStax AstraDB (Cassandra with vector search) |
| Relational store | PostgreSQL 16 |
| File parsing | Apache PDFBox (PDF), Apache POI (Word, Excel), Apache Commons CSV |
| File storage | Local disk (V1). Behind a single service class so it can be swapped for S3 |

### Key design decisions

| Decision | Why | Trade-off |
|---|---|---|
| **Modular monolith** organised by feature package | One deployable, clear module boundaries, easy to split later | Scales as a single unit |
| **Two stores**: AstraDB for vectors, PostgreSQL for everything else | Each does what it is best at. Chunk text is mirrored in PostgreSQL so summaries and flashcards never need the vector store | The two must be kept in sync (see [Limitations](#limitations-and-roadmap)) |
| **Asynchronous ingestion** in a dedicated `@Async` bean | Large files would otherwise block the HTTP request. A separate bean is required because `@Async` works through Spring's proxy | In-flight jobs are lost if the app restarts mid-processing |
| **Strategy pattern for parsers**, chosen by file extension | New formats are added by implementing one interface. Extensions are used because browsers report unreliable MIME types (Windows reports `.csv` as `application/vnd.ms-excel`) | None significant |
| **Format-aware chunking** | Splitting a table by characters separates values from column names and cuts rows in half | More code than a single splitter |
| **Dataset profile chunks for tables** | Row search cannot answer "how many rows?" or "what is the average?". A deterministic profile can | Statistics cover only the rows that were indexed |
| **Metadata on every vector** (`documentId`, `documentName`, `pageNumber`, `sourceType`, `sheetName`, `rowStart`, `rowEnd`) | Enables citations such as `sales.xlsx · Sheet "Q1" · rows 40–52` | Slightly larger vector records |
| **Over-fetch then filter at retrieval** | The pinned vector-store version has no server-side metadata filter. Retrieval fetches 3× the candidates, then scopes to a document and drops vectors of deleted documents | Extra work per query |
| **Grounded generation prompt** | The model is told to answer only from the retrieved context, to cite sources, and not to present partial table rows as whole-table totals | The model may answer "not found" more often, by design |
| **Server-Sent Events for streaming** | One-way token streaming, simple, works through proxies | Not bidirectional |
| **Flyway owns the schema** (`ddl-auto=validate`) | Reproducible, reviewable database changes | Every schema change needs a migration file |
| **LangChain4j without Spring Boot starters** | Beans are declared explicitly, which avoids auto-configuration clashes between library versions | A little more configuration code |

### Document ingestion pipeline

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant UI as React UI
    participant API as DocumentController
    participant DS as DocumentService
    participant PS as Processing worker
    participant PR as Parser
    participant CH as ChunkingService
    participant EM as OpenAI Embeddings
    participant AV as AstraDB
    participant PG as PostgreSQL

    User->>UI: Drop file(s)
    UI->>API: POST /v1/documents/upload
    API->>DS: uploadDocument(file)
    DS->>PG: insert document (UPLOADING)
    DS->>DS: store file on disk
    DS-->>PS: process(id, storageKey) async
    DS-->>UI: 202 Accepted + documentId
    loop every 3 seconds
        UI->>API: GET /v1/documents/{id}/status
    end
    PS->>PG: status = PROCESSING
    PS->>PR: parse(file) chosen by file type
    PR-->>PS: pages or tables
    PS->>CH: chunk
    CH-->>PS: text chunks, or row chunks plus profile chunks
    PS->>EM: embed in parallel batches
    PS->>AV: store vectors and metadata in parallel batches
    PS->>PG: save chunk rows, status = READY (or FAILED with a reason)
```

Document lifecycle:

```mermaid
stateDiagram-v2
    [*] --> UPLOADING
    UPLOADING --> PROCESSING: worker picks it up
    PROCESSING --> READY: indexed
    PROCESSING --> FAILED: parse or embedding error
    READY --> [*]
    FAILED --> [*]
```

How each format is indexed:

| Format | Parser | Unit of indexing | Citation shown |
|---|---|---|---|
| PDF | Apache PDFBox | Text per page, split with overlap | `Page N` |
| Word `.docx` | Apache POI | Paragraph groups, split with overlap | `Page N` (section index) |
| TXT / Markdown | UTF-8 text | Blank-line sections, split with overlap | `Page N` (section index) |
| CSV / TSV | Apache Commons CSV (encoding and delimiter auto-detected) | Whole rows grouped into chunks, plus a dataset profile | `rows a–b` |
| Excel `.xlsx` / `.xlsm` | Apache POI streaming (SAX) reader | Per sheet: row chunks plus a dataset profile | `Sheet "X" · rows a–b` |
| Excel `.xls` | Apache POI (HSSF) | Same as `.xlsx` | `Sheet "X" · rows a–b` |

Tables are rendered as `Row 12: Name=Ana; Dept=Eng; Salary=85000`, and every chunk repeats the source and column list, so a chunk makes sense on its own. Row numbers match the numbers Excel shows.

### Retrieval and answer generation

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant UI as Chat UI
    participant CS as ChatService
    participant RS as RetrievalService
    participant EM as OpenAI Embeddings
    participant AV as AstraDB
    participant PG as PostgreSQL
    participant LLM as GPT-4o

    User->>UI: Ask a question
    UI->>CS: POST /v1/chat/stream
    CS->>RS: retrieve(question, optional document scope)
    RS->>EM: embed the question
    RS->>AV: similarity search (over-fetch)
    RS->>PG: drop vectors of deleted documents
    RS-->>CS: top chunks with source labels
    CS->>PG: load the last 10 messages
    CS->>LLM: system prompt + context + history + question
    LLM-->>UI: tokens (SSE)
    CS-->>UI: sources event (citations)
    CS->>PG: save question and answer
```

Defaults: 5 results, minimum similarity 0.70, last 10 messages of history. All are configurable (see [Configuration Reference](#configuration-reference)).

### Data model

```mermaid
erDiagram
    DOCUMENTS ||--o{ DOCUMENT_CHUNKS : has
    DOCUMENTS ||--o{ FLASHCARDS : has
    DOCUMENTS ||--o{ CHAT_SESSIONS : "scopes (optional)"
    CHAT_SESSIONS ||--o{ CHAT_MESSAGES : contains

    DOCUMENTS {
        uuid id PK
        varchar original_name
        varchar storage_key
        varchar file_type
        bigint file_size_bytes
        varchar status
        int chunk_count
        varchar status_message
        text summary
        text_array tags
        timestamptz created_at
    }
    DOCUMENT_CHUNKS {
        uuid id PK
        uuid document_id FK
        varchar vector_id
        int chunk_index
        text chunk_text
        int page_number
    }
    FLASHCARDS {
        uuid id PK
        uuid document_id FK
        text question
        text answer
        varchar difficulty
    }
    CHAT_SESSIONS {
        uuid id PK
        uuid document_id FK
        varchar title
        int message_count
    }
    CHAT_MESSAGES {
        uuid id PK
        uuid session_id FK
        varchar role
        text content
    }
```

AstraDB holds one record per chunk: `row_id`, `body_blob` (chunk text), `vector` (1536 floats) and metadata (`documentId`, `documentName`, `pageNumber`, `chunkIndex`, `sourceType`, and for tables `sheetName`, `rowStart`, `rowEnd`).

### Repository layout

```
knowbuddy/
├── backend/                         Spring Boot application
│   └── src/main/java/com/knowbuddy/
│       ├── config/                  OpenAI, AstraDB, async pool, CORS
│       ├── common/                  ApiResponse envelope, exceptions, global handler
│       ├── document/
│       │   ├── controller/          upload, list, status, download, delete
│       │   ├── service/             DocumentService, DocumentProcessingService, StorageService
│       │   ├── parser/              DocumentParser + PDF, DOCX, text, CSV, Excel parsers
│       │   ├── tabular/             table collection, profiling, chunking, encoding detection
│       │   ├── model/ dto/ repository/
│       ├── rag/                     ChunkingService, EmbeddingService, IngestionPipeline, RetrievalService
│       ├── intelligence/            summary, tags, flashcards
│       ├── chat/                    sessions, messages, streaming
│       └── search/                  semantic search
│   └── src/main/resources/db/migration/   Flyway migrations (V1, V2, ...)
├── frontend/                        React application
│   └── src/
│       ├── api/                     one service module per backend module
│       ├── components/              common, document, chat, intelligence, search, layout
│       ├── hooks/                   TanStack Query hooks
│       ├── pages/                   Library, DocumentDetail, Chat, Search, Flashcards, Settings
│       └── theme/ utils/ context/
├── docs/screenshots/                images used in this README
└── README.md
```

---

## Getting Started

### Prerequisites

| Tool | Version |
|---|---|
| JDK | 17 or newer |
| Maven | 3.9 or newer |
| Node.js | 18 or newer |
| PostgreSQL | 14 or newer (16 tested) |
| Accounts | [OpenAI API key](https://platform.openai.com/api-keys), [DataStax Astra](https://astra.datastax.com) (a free tier is enough to start) |

### 1. Clone the repository

```bash
git clone https://github.com/<your-username>/knowbuddy.git
cd knowbuddy
```

### 2. Set up PostgreSQL

Use a local installation, or start one with Docker:

```bash
docker run -d --name knowbuddy-postgres \
  -e POSTGRES_DB=knowbuddy -e POSTGRES_USER=knowbuddy -e POSTGRES_PASSWORD=change-me \
  -p 5432:5432 postgres:16-alpine
```

With a local installation, create the user and database:

```sql
CREATE USER knowbuddy WITH PASSWORD 'change-me';
CREATE DATABASE knowbuddy OWNER knowbuddy;
```

Tables are created automatically by Flyway on first start.

### 3. Set up AstraDB

1. In the Astra console create a database of type **Serverless (Vector)**. Name it `knowbuddy` and name the keyspace `knowbuddy`.
2. Note the **Database ID** and **region** from the database overview.
3. Generate an **Application Token** with the *Database Administrator* role. It starts with `AstraCS:`. It is shown only once.
4. **Do not create the table or indexes yourself.** The application creates `document_embeddings` with the right vector size on first start. Creating them manually causes a *duplicate index* error.

### 4. Get an OpenAI API key

Create a key in the OpenAI dashboard. The application uses `gpt-4o` for chat and `text-embedding-3-small` for embeddings.

### 5. Configure environment variables

Secrets are read from environment variables and are never committed. Spring Boot does **not** read a `.env` file by itself, so set them in the shell (or in your IDE run configuration) before starting the backend.

| Variable | Required | Default | Description |
|---|---|---|---|
| `OPENAI_API_KEY` | yes | | OpenAI API key |
| `ASTRA_DB_TOKEN` | yes | | Astra application token (`AstraCS:...`) |
| `ASTRA_DB_ID` | yes | | Astra database ID (UUID) |
| `ASTRA_DB_REGION` | no | `us-east-2` | Astra database region |
| `ASTRA_DB_KEYSPACE` | no | `knowbuddy` | Keyspace |
| `ASTRA_DB_TABLE` | no | `document_embeddings` | Vector table (created automatically) |
| `DB_HOST` / `DB_PORT` | no | `localhost` / `5432` | PostgreSQL address |
| `DB_NAME` / `DB_USER` / `DB_PASSWORD` | no | `knowbuddy` | PostgreSQL credentials |
| `STORAGE_BASE_PATH` | no | `./uploads` | Folder where uploaded files are stored |

Windows (CMD):

```cmd
set OPENAI_API_KEY=sk-...
set ASTRA_DB_TOKEN=AstraCS:...
set ASTRA_DB_ID=00000000-0000-0000-0000-000000000000
```

macOS / Linux:

```bash
export OPENAI_API_KEY=sk-...
export ASTRA_DB_TOKEN=AstraCS:...
export ASTRA_DB_ID=00000000-0000-0000-0000-000000000000
```

Do not wrap values in quotes inside an IDE run configuration, and make sure there is no trailing space.

### 6. Run the backend

```bash
cd backend
mvn spring-boot:run
```

The API is served at `http://localhost:8085/api`. Check it:

```bash
curl http://localhost:8085/api/actuator/health
# {"status":"UP", ...}
```

On startup the log shows `Local file storage initialized at: <folder>`. Confirm it is the folder you expect.

### 7. Run the frontend

```bash
cd frontend
npm install
npm run dev
```

Open `http://localhost:3000`. The Vite dev server proxies `/api` to `http://localhost:8085`, so no CORS setup is needed. If your backend uses another port, change the proxy target in `vite.config.js`.

### 8. Smoke test

1. Open the **Library** and upload a small PDF. Its status should go `Uploading → Processing → Ready`.
2. Upload a small CSV or Excel file.
3. Open **Chat**, pick a document, and ask a question about its content. Expand the sources under the answer.
4. Open **Search** and run a query.
5. Open the document and click **Enrich** to generate a summary and tags.

---

## Configuration Reference

Set these in `application.properties`. Defaults are shown.

| Property | Default | Effect |
|---|---|---|
| `server.port` | `8085` | HTTP port |
| `server.servlet.context-path` | `/api` | URL prefix |
| `spring.servlet.multipart.max-file-size` | `50MB` | Maximum upload size |
| `knowbuddy.rag.chunk-size` | `1000` | Characters per prose chunk |
| `knowbuddy.rag.chunk-overlap` | `150` | Overlap between prose chunks |
| `knowbuddy.rag.table-chunk-size` | `1200` | Target characters per table row chunk |
| `knowbuddy.rag.max-results` | `5` | Chunks retrieved per question |
| `knowbuddy.rag.min-score` | `0.70` | Minimum similarity (0 to 1) |
| `knowbuddy.rag.over-fetch-factor` | `3` | Candidates fetched per requested result before filtering |
| `knowbuddy.ingestion.max-rows-per-sheet` | `50000` | Data rows indexed per sheet or CSV |
| `knowbuddy.ingestion.max-chunks-per-document` | `8000` | Hard cap on chunks per file |
| `knowbuddy.intelligence.max-tags` | `8` | Tags generated per document |
| `knowbuddy.intelligence.flashcard-count` | `10` | Flashcards generated per document |
| `knowbuddy.storage.local.base-path` | `./uploads` | File storage folder |

Use forward slashes in paths, even on Windows (`C:/data/uploads`). Backslashes are escape characters in `.properties` files.

---

## API Reference

Base URL: `http://localhost:8085/api`. Every JSON response uses this envelope:

```json
{ "success": true, "message": "optional", "data": { }, "timestamp": "2026-01-01T10:00:00Z" }
```

Errors return `success: false` with an `errorCode` and `message`.

### Documents

| Method | Path | Description |
|---|---|---|
| POST | `/v1/documents/upload` | Multipart upload (field `file`). Returns `202` and the `documentId` immediately |
| GET | `/v1/documents` | List all documents (add `?status=READY` to filter) |
| GET | `/v1/documents/{id}` | One document's metadata |
| GET | `/v1/documents/{id}/status` | Status, chunk count and any status message (poll this) |
| GET | `/v1/documents/{id}/download` | Download the original file |
| GET | `/v1/documents/search?q=` | Search documents by file name |
| DELETE | `/v1/documents/{id}` | Delete the document, its file and chunk records |

### Intelligence

| Method | Path | Description |
|---|---|---|
| POST | `/v1/documents/{id}/intelligence/summarize` | Generate and save a summary |
| POST | `/v1/documents/{id}/intelligence/tags` | Generate and save topic tags |
| POST | `/v1/documents/{id}/intelligence/flashcards` | Generate flashcards (replaces existing ones) |
| GET | `/v1/documents/{id}/intelligence/flashcards` | Read saved flashcards |
| POST | `/v1/documents/{id}/intelligence/enrich` | Summary and tags in one call |

### Chat

| Method | Path | Description |
|---|---|---|
| POST | `/v1/chat` | Blocking answer with sources |
| POST | `/v1/chat/stream` | Streaming answer (SSE): token events, then a `sources` event, then `done` |
| POST | `/v1/chat/sessions` | Create a session (`documentId`, `title` optional) |
| GET | `/v1/chat/sessions` | List sessions |
| GET | `/v1/chat/sessions/{id}/history` | Messages of a session |
| DELETE | `/v1/chat/sessions/{id}` | Delete a session |

### Search

| Method | Path | Description |
|---|---|---|
| POST | `/v1/search` | Body: `{ "query", "topK", "minScore", "documentId" }` |
| GET | `/v1/search?q=&topK=&minScore=&documentId=` | Same, as query parameters |

### Examples

```bash
# Upload
curl -F "file=@report.pdf" http://localhost:8085/api/v1/documents/upload

# Poll status
curl http://localhost:8085/api/v1/documents/<id>/status

# Ask a question (blocking)
curl -X POST http://localhost:8085/api/v1/chat \
  -H "Content-Type: application/json" \
  -d '{"question":"What are the main conclusions?","documentId":"<id>"}'

# Semantic search
curl -X POST http://localhost:8085/api/v1/search \
  -H "Content-Type: application/json" \
  -d '{"query":"gradient descent","topK":5,"minScore":0.7}'
```

---

## Standard Operating Procedures

### SOP 1: Using KnowBuddy as an end user

**A. Add files**

1. Open **Library** and click **Upload Document**.
2. Drag in one or more files (`.pdf`, `.docx`, `.txt`, `.md`, `.csv`, `.tsv`, `.xlsx`, `.xls`; up to 50 MB each), or click **Browse files**.
3. Wait until each file's badge shows **Ready**. Processing happens in the background, so you can keep working.
4. If a file shows **Failed**, read the reason on its card (for example: password-protected workbook, scanned PDF with no text). Fix the file, delete the entry and upload again.
5. If a card shows an amber note such as *"indexed the first 50,000 of 412,330 rows"*, the file was only partly indexed. Split it or filter it before uploading if you need the rest.

**B. Understand a file quickly**

1. Open the document and click **Enrich** to generate a summary and tags (or generate them separately).
2. Open the **Flashcards** tab to generate cards, flip them with a click, and move with the arrow keys. Filter by difficulty and shuffle.

**C. Ask questions**

1. Open **Chat**, click **New chat**, and optionally pick **Scope to document** to restrict answers to one file.
2. Ask your question and read the streaming answer.
3. Expand the sources under the answer to see exactly which page, or which sheet and rows, were used.
4. Ask follow-up questions in the same chat. The last 10 messages are used as context.

**D. Search by meaning**

1. Open **Search** and type a question or concept.
2. Use the filter button to change the number of results, the minimum similarity, or to scope to one document.
3. Open a result's document with the link icon.

**E. Get better answers from spreadsheets**

| Works well | Works poorly |
|---|---|
| "What was shipped on order 1042?" | "What is the total revenue across all rows?" on a very large table |
| "Which employees are in the Legal department?" | "Rank all 80,000 customers by spend" |
| "What columns does this file have and how many rows?" | Anything that needs every row to be read |

Questions about the whole table (row count, minimum, maximum, average, sum, common values) are answered from the dataset profile. Questions that need a calculation over every row are outside what this version does (see [Roadmap](#limitations-and-roadmap)).

**F. Manage files**

Use the card menu to chat with a file, download the original, or delete it. Search the Library by name or tag and filter by status or type.

### SOP 2: Running and operating the system

**Daily start and stop**

1. Start PostgreSQL.
2. Set the environment variables, then start the backend (`mvn spring-boot:run`).
3. Confirm `GET /api/actuator/health` returns `UP`.
4. Start the frontend (`npm run dev`).

**What to watch in the backend log**

| Log line | Meaning |
|---|---|
| `Local file storage initialized at ...` | Where files are really being written |
| `Parsed '<file>' (<type>) in N ms` | Parsing finished |
| `Embedded N chunks in N ms` / `Stored N vectors in AstraDB` | Embedding and vector storage finished |
| `Document <id> READY: N chunks` | Ingestion succeeded |
| `Processing failed for document ...` | Ingestion failed. The reason is saved on the document |

**Reset procedure (start over with a clean knowledge base)**

1. Stop the backend.
2. AstraDB (CQL console): `DROP TABLE knowbuddy.document_embeddings;`
3. PostgreSQL: `TRUNCATE documents CASCADE;`
4. Delete the contents of the uploads folder.
5. Start the backend. The vector table is recreated automatically.

**Changing the embedding model**

Vectors from different models cannot be compared, and each model has its own vector size.

1. Change the model name and set `astradb.embedding-dimension` to the new size.
2. Run the reset procedure above.
3. Re-upload your files.

**Smoke-test checklist before a release**

- [ ] Upload one file of each format (PDF, DOCX, TXT, MD, CSV, XLSX). Each reaches Ready.
- [ ] Upload an unsupported file (for example `.exe`). A clear error appears.
- [ ] Chat about a PDF. The answer shows page citations.
- [ ] Chat about a spreadsheet. The answer shows sheet and row citations.
- [ ] Search returns results and the scope filter works.
- [ ] Enrich and Flashcards work on one document.
- [ ] Delete a document. It disappears from the Library and no longer appears in answers.

### SOP 3: Adding support for a new file format

1. Add the type and its extension(s) to `FileType`, and set whether it is tabular.
2. Create a parser: a Spring `@Component` that implements `DocumentParser`. Return `pageTexts` for prose, or build a table with `TableCollector` for tabular data.
3. Add any new library to `pom.xml`.
4. Add the extension to `ACCEPTED_FILE_TYPES` and `FILE_TYPE_META` in `frontend/src/utils/index.js`.
5. Test with a normal file, an empty file, a corrupted file and a very large file.
6. Document the format in the table in this README.

---

## Troubleshooting

| Symptom | Likely cause and fix |
|---|---|
| Startup fails with `auth-manager returned 401 ... /v2/admin/tokens` | The Astra token is wrong, revoked, or not what the app received. Generate a new *Application Token* (starts with `AstraCS:`) and check the variable is set in the same terminal or IDE configuration that starts the app |
| `Cannot create duplicate storage-attached index on column: vector` | The table or indexes were created by hand. Drop them in the CQL console and let the app create them |
| `Could not reach any contact point 127.0.0.1:9042` | Spring's Cassandra auto-configuration is active. Exclude `CassandraAutoConfiguration` and related classes (already done in this project) |
| `ClassNotFoundException: ...ContentRetriever` | A LangChain4j Spring Boot starter is on the classpath. Remove `langchain4j-spring-boot-starter` and `langchain4j-open-ai-spring-boot-starter` and use the plain libraries |
| `password authentication failed for user "knowbuddy"` | The PostgreSQL user or password does not match the configuration. Reset it with `ALTER USER knowbuddy WITH PASSWORD '...'` |
| `Invalid 'input': array length must be 2048 or less` | An embedding call sent too many chunks at once. The pipeline batches requests; do not bypass `EmbeddingService` |
| Embedding timeouts on large files | Lower `knowbuddy.ingestion.max-rows-per-sheet`, or retry. Check your OpenAI rate limits |
| `Stored file not found on disk` | The storage folder changed after upload. Storage keys are relative, so move the old `documents` folder into the new base path, or re-upload |
| Document stuck on `PROCESSING` | The app restarted while it was processing. Delete the entry and upload again |
| Frontend shows "Could not load documents" | The backend is not running, or the Vite proxy points to the wrong port |

---

## Limitations and Roadmap

### Known limitations (V1.0)

- **No authentication or multi-user support.** Everything is shared by whoever can reach the app.
- **Deleting a document does not remove its vectors from AstraDB.** They are hidden at retrieval time but still occupy storage.
- **Tables are searched by similarity, not computed.** Aggregations over a large table (totals, group-by) are not reliable.
- **Large tables are partly indexed** (default 50,000 rows per sheet). The UI says so.
- **Scanned PDFs are not supported** (no OCR). Legacy `.doc` and `.pptx` are not supported.
- **Summaries, tags and flashcards use a sample from the start of the document**, so they reflect the opening sections of very long files.
- **Citations are not saved in chat history.** They appear on live answers only.
- **Jobs do not survive a restart.** There is no persistent queue.
- **The Settings page stores preferences in the browser only.** Retrieval parameters are set in `application.properties`.
- **Files are stored on local disk.**

### Roadmap

- [ ] User accounts and per-user libraries
- [ ] S3-compatible file storage
- [ ] Docker Compose for the full stack and a GitHub Actions pipeline (build, test, lint)
- [ ] Automated tests for parsers, chunking and retrieval
- [ ] Native metadata filters and vector deletion (requires a newer LangChain4j)
- [ ] Hybrid search (keyword plus vector) and a re-ranker
- [ ] A query layer for tables (SQL or dataframe) so aggregation questions are exact
- [ ] OCR for scanned PDFs; `.doc` and `.pptx` support
- [ ] Persistent ingestion queue with retry
- [ ] Persist citations in chat history
- [ ] RAG evaluation set to measure retrieval and answer quality

---

## Contributing

Contributions are welcome: bug reports, documentation fixes, new file formats and roadmap items.

### Ways to help

- **Report a bug.** Open an issue with the steps to reproduce, what you expected, what happened, the file type involved (never attach confidential files), and the relevant log lines.
- **Suggest a feature.** Open an issue describing the problem first, then the proposed solution.
- **Pick up work.** Look for issues labelled `good first issue` or `help wanted`, or any item in the roadmap. Comment on it before starting so work is not duplicated.

### Development workflow

1. **Fork** the repository and clone your fork.
2. **Create a branch** from `main`: `feature/<short-name>`, `fix/<short-name>` or `docs/<short-name>`.
3. **Make your change** following the standards below.
4. **Test it** with the smoke-test checklist in [SOP 2](#sop-2-running-and-operating-the-system). Run `npm run build` in `frontend/` and `mvn clean verify` in `backend/`.
5. **Commit** using [Conventional Commits](https://www.conventionalcommits.org): `feat: add pptx parser`, `fix: handle empty sheets`, `docs: clarify setup`.
6. **Open a pull request** against `main`. Describe what changed and why, link the issue, and attach screenshots for UI changes.

### Pull request checklist

- [ ] The change is focused on one thing
- [ ] No secrets, keys, tokens or personal files are included
- [ ] Database changes are made through a new Flyway migration (never edit an applied one)
- [ ] New endpoints return the `ApiResponse` envelope and are added to the API reference
- [ ] New settings are documented in the configuration reference
- [ ] Tests or a clear manual test description are included
- [ ] The README is updated if behaviour changed

### Coding standards

**Backend**

- Constructor injection with Lombok `@RequiredArgsConstructor`; no field injection in new code.
- Controllers stay thin. Business logic belongs in services.
- Parsers implement `DocumentParser` and throw `DocumentProcessingException` with a message a user can act on.
- Long-running work must not run on the HTTP thread. Put it in a separate Spring bean annotated `@Async` and call it from another bean, because a call on `this` bypasses the proxy and runs synchronously.
- Do not hard-code credentials. Read them from environment variables.

**Frontend**

- Function components and hooks. Server state goes through TanStack Query hooks in `src/hooks`.
- API calls live in `src/api`, one module per backend module.
- Use the MUI theme for colours and spacing instead of hard-coded values.
- Keep user-visible text clear and free of internal jargon.

### Code of conduct

Be respectful and constructive. Assume good intent, give specific and kind feedback, and keep discussion focused on the work. Harassment or discrimination of any kind is not tolerated.

---

## Security

- Keep `OPENAI_API_KEY`, `ASTRA_DB_TOKEN` and database passwords out of Git. Use environment variables or a secrets manager.
- Revoke any key that was ever committed, even briefly, and create a new one.
- V1.0 has no authentication. Do not expose it to the public internet as it is.
- Uploaded files and their text are sent to OpenAI for embeddings and answers. Do not upload data your policies do not allow to be processed by a third party.
- To report a security issue, please contact the maintainer privately instead of opening a public issue.

---

## License

Distributed under the MIT License. See [`LICENSE`](LICENSE) for details.

---

## Acknowledgements

Built with [Spring Boot](https://spring.io/projects/spring-boot), [LangChain4j](https://github.com/langchain4j/langchain4j), [OpenAI](https://openai.com), [DataStax Astra](https://astra.datastax.com), [React](https://react.dev) and [Material UI](https://mui.com).

**Maintainer:** [@your-username](https://github.com/sushantjadhav416) · Questions and ideas are welcome in [Issues](https://github.com/sushantjadhav416/knowbuddy/issues).
