# Order MCP Server 🛍️

A beginner-friendly **Model Context Protocol (MCP)** server built with **Spring Boot** and **Spring AI**.

It exposes two e-commerce business functions as **AI-callable tools**:

| Tool | What it does |
|------|--------------|
| `getOrderDetails(orderId)` | Returns an order's status (`SHIPPED` / `PROCESSING` / `DELIVERED`) and amount |
| `issueRefund(orderId, reason)` | Processes a refund and returns a confirmation message |

An AI client (a separate app) connects to this server, **automatically discovers** these tools, and lets a language model call them to answer customer-support questions.

---

## 🧠 First, what is MCP? (read this if you're new)

Large Language Models (LLMs) are great at language but can't, on their own, look up *your* order data or trigger *your* refund logic. **MCP is a standard way to give an AI model "tools" it can call** — like giving a smart assistant a set of buttons it's allowed to press.

- **MCP Server** (this project) = the side that *owns and exposes* the tools (your business logic).
- **MCP Client** (a separate app) = the side that *connects, discovers the tools, and calls them* on behalf of an LLM.
- **SSE (Server-Sent Events)** = the transport. The client opens a long-lived HTTP connection and the server streams responses back over it.

Think of it like a restaurant:
- The **kitchen** (this server) knows how to cook specific dishes (tools).
- The **menu** is published so anyone can see what's available (`tools/list`).
- The **waiter** (the client + LLM) reads the menu and places orders (`tools/call`).

---

## 🏗️ Architecture

```
                          SSE (port 8081)
 ┌───────────────────────┐   tools/list    ┌──────────────────────────────┐
 │  Spring AI Client App │ ───────────────▶ │      Order MCP Server        │
 │      (port 8080)      │   tools/call     │        (this project)        │
 │   [ separate app ]    │ ◀─────────────── │                              │
 └───────────────────────┘   JSON results   │  OrderService                │
        ▲                                    │   ├─ getOrderDetails  @Tool  │
        │ asks in plain English              │   └─ issueRefund      @Tool  │
     👤 User                                 └──────────────────────────────┘
```

> This repository is **only the server** (the right-hand box). The client on port 8080 is a separate Spring Boot app.

---

## 🔄 The end-to-end flow (step by step)

1. **Startup** — The server boots on port **8081**. Spring AI scans for tools and logs `Registered tools: 2`.
2. **Connect** — The client opens an SSE stream at `GET http://localhost:8081/sse`.
3. **Session handshake** — The server replies with a private message endpoint:
   `event: endpoint` → `data: /mcp/message?sessionId=...`
4. **`initialize`** — The client and server exchange capabilities and identity
   (server announces itself as `order-mcp-server` v`0.0.1`).
5. **`tools/list`** — The client asks "what tools do you have?" The server returns both tools
   **plus their descriptions and input schemas**. The descriptions are what the LLM reads to
   decide *when* to use each tool — so writing clear ones matters.
6. **`tools/call`** — When the LLM decides to act, the client sends a call like
   `getOrderDetails({ orderId: "A100" })`. The server runs the Java method and streams back the result.
7. **Answer** — The client feeds the tool result back to the LLM, which replies to the user in plain English.

> 🔑 Key detail: the tool *result* does **not** come back in the POST's HTTP response — it is
> pushed asynchronously over the **SSE stream** opened in step 2, matched by the request `id`.

---

## 📂 Project structure

```
src/main/java/ai/rajesh/mcp/server/sb/
├── McpServerSbApplication.java     # Spring Boot entry point (main method)
├── domain/
│   ├── OrderDetails.java           # record: what getOrderDetails returns
│   └── RefundResult.java           # record: what issueRefund returns
├── service/
│   └── OrderService.java           # the business logic + @Tool definitions
└── config/
    └── ToolConfig.java             # registers the tools with the MCP server

src/main/resources/
└── application.properties          # port 8081 + MCP server name/version
```

### Why these files?

**`OrderService.java`** — the heart of it. Each method annotated with `@Tool` becomes a tool the
AI can call. The `description` is the tool's "menu entry"; `@ToolParam` documents each argument.

```java
@Tool(description = "Retrieve the current details of a customer's order by its order ID...")
public OrderDetails getOrderDetails(
        @ToolParam(description = "The unique order identifier, e.g. 'A100'.") String orderId) {
    ...
}
```

**`ToolConfig.java`** — one `@Bean` that hands the service to Spring AI. The MCP auto-configuration
finds any `ToolCallbackProvider` bean and publishes its `@Tool` methods over SSE:

```java
@Bean
public ToolCallbackProvider orderTools(OrderService orderService) {
    return MethodToolCallbackProvider.builder()
            .toolObjects(orderService)
            .build();
}
```

**`domain/` records** — plain immutable data holders. We keep only the two *return* types here;
the *request* shapes live in the client app, because the tools take simple flat parameters
(`orderId`, `reason`) which produce a cleaner input schema for the LLM.

---

## 🧰 Tech stack

| Piece | Version / Choice |
|-------|------------------|
| Java | 21 |
| Spring Boot | 3.5.16 |
| Spring AI | 1.1.8 (`spring-ai-bom`) |
| MCP starter | `spring-ai-starter-mcp-server-webflux` (SSE transport) |
| Web server | Netty (reactive, via WebFlux) |

---

## ▶️ How to run

From the project root:

```bash
# Windows
.\mvnw.cmd spring-boot:run

# macOS / Linux
./mvnw spring-boot:run
```

You should see:

```
McpServerAutoConfiguration : Registered tools: 2
NettyWebServer            : Netty started on port 8081 (http)
Started McpServerSbApplication ...
```

The server is now live at **http://localhost:8081/sse**.

---

## 🧪 How to smoke-test it manually (without the client)

MCP uses a session-based SSE flow, so we open the stream first, grab the session endpoint, then
POST JSON-RPC messages. Responses arrive on the SSE stream.

```bash
BASE=http://localhost:8081

# 1) Open the SSE stream (leave running in one terminal). Note the printed message endpoint:
curl -N $BASE/sse
#   event:endpoint
#   data:/mcp/message?sessionId=XXXX

# 2) In a second terminal, use that endpoint for every POST below:
EP="/mcp/message?sessionId=XXXX"

# 3) Handshake
curl -X POST "$BASE$EP" -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{},"clientInfo":{"name":"smoke","version":"1.0"}}}'
curl -X POST "$BASE$EP" -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","method":"notifications/initialized"}'

# 4) List tools
curl -X POST "$BASE$EP" -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":2,"method":"tools/list"}'

# 5) Call a tool
curl -X POST "$BASE$EP" -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"getOrderDetails","arguments":{"orderId":"A100"}}}'
```

Watch the **first terminal** (the SSE stream) for the results. Expected for step 5:

```json
{"orderId":"A100","status":"SHIPPED","amount":249.99}
```

### Sample data available for testing

| orderId | status | amount |
|---------|--------|--------|
| `A100` | SHIPPED | 249.99 |
| `A200` | PROCESSING | 89.50 |
| `A300` | DELIVERED | 15.00 |

Any other id returns `NOT_FOUND`.

---

## 🔌 Connecting the client app

The separate Spring AI client (port 8080) just needs to point at this server:

- **URL:** `http://localhost:8081`
- **SSE endpoint:** `/sse`

Once connected, the client discovers `getOrderDetails` and `issueRefund` automatically — no manual
wiring of the tools on the client side.

---

## ⚙️ Configuration reference (`application.properties`)

```properties
server.port=8081                              # this server's port
spring.ai.mcp.server.name=order-mcp-server    # name advertised during initialize
spring.ai.mcp.server.version=0.0.1            # version advertised during initialize
```

---

## 📚 Glossary

- **MCP** — Model Context Protocol; a standard for exposing tools/data to AI models.
- **Tool** — a function the AI is allowed to call (here, a `@Tool`-annotated Java method).
- **SSE** — Server-Sent Events; a one-way streaming HTTP channel the server uses to push results.
- **JSON-RPC** — the message format MCP uses (`method`, `params`, `id`).
- **`ToolCallbackProvider`** — the Spring AI object that supplies tools to the MCP server.
```
