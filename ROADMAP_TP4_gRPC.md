# HAI704I · TP4 gRPC: roadmap

Hotels → Agencies → Comparator, built in gRPC Java, learning from the teacher's `bonjour-grpc` example.

How to read this: **Part 1** extracts what the example teaches. **Part 2** is the build roadmap (phases 0-9, mapped to steps A0-A7). **Part 3** is a design cheat-sheet (a *starting point* to challenge, not to copy blindly, because the report grades your justifications). **Part 4** is how to drive Claude Code. Appendices have a `CLAUDE.md` template and prompt templates.

---

## Part 1. What `bonjour-grpc` teaches (and what it doesn't)

### The whole gRPC cycle in 5 files

| File | Role | Lesson to carry into the TP |
|---|---|---|
| `accueil.proto` | The contract | `package hai704i.bonjour.v1` names the service **on the wire** (`/hai704i.bonjour.v1.Accueil/Saluer`). `java_package` only names the generated Java. `java_multiple_files = true` gives one class per message. **One request + one response message per method.** A server stream is `returns (stream X)`. |
| `pom.xml` | Build | Import `grpc-bom` and `protobuf-bom`. `protobuf-maven-plugin` runs `protoc` + `protoc-gen-grpc-java` at every build (`@generated=omit` avoids a `javax.annotation` dependency). `grpc-services` = reflection. `grpc-inprocess` = tests. `exec-maven-plugin` with ids `serveur` / `client` gives `mvn exec:java@serveur`. |
| `ServiceAccueil` | Your service code | Extend the **generated** `AccueilImplBase`, override one method per RPC. **Exactly one terminal event per call**: `onCompleted()` OR `onError()`, never both, never twice, and `return` right after `onError`. Errors are `Status.X.withDescription(..).asRuntimeException()`. |
| `ServeurBonjour` | Server process | `Grpc.newServerBuilderForPort(port, creds).addService(...).addService(ProtoReflectionServiceV1.newInstance())`. The port comes from `args[0]`. A shutdown hook stops it cleanly. |
| `ClientBonjour` | Client process | **One `ManagedChannel`, created once**, closed in `finally`. A stub (`newBlockingStub`) looks like a local method call. **Every call gets `withDeadlineAfter(...)`.** Failures arrive as `StatusRuntimeException` → read `getStatus().getCode()`. Target is `host:port`, **not** a URL. |
| `ServiceAccueilTest` | Tests | In-process server + channel (no network, same JVM, same service code). Asserts on both values and **status codes**. |

Server-stream detail worth copying: in `saluerPlusieursFois`, the service casts to `ServerCallStreamObserver` and checks `isCancelled()` **before each send**. The server is not interrupted automatically when a client gives up. You need this exact pattern for step A5.

### What the example does NOT show (you must work these out)

| Missing | Needed for | Where to look |
|---|---|---|
| Reading **metadata** (agency id + secret) on the server | A3 | Needs a `ServerInterceptor` (see Part 3.4). Annex 2 has one. |
| Sending metadata from a client | A3/A4 | `MetadataUtils.newAttachHeadersInterceptor(...)` on the stub. |
| Multi-module Maven, contracts shared as a dependency | whole TP | Part 2, Phase 1 |
| Spring Boot + JPA/H2 | A3 | Annex 2 (`employe-grpc-demo.zip`), which I have **not** seen: copy its structure for the hotel. |
| Parallel fan-out with partial failure | A4/A5/A6 | Part 3.5 |
| Idempotent writes | A3/A5 | Part 3.3 |
| A process that is **both server and client** | A5 | The agency. Part 2, Phase 6 |

---

## Part 2. The roadmap

### Target architecture

```
comparateur (CLI, gRPC client only)
   ==> agence-A (gRPC server for comparator; gRPC client of hotels)   port 50061
   ==> agence-B                                                       port 50062
          --> hotel-1  (gRPC server + JPA/H2)   port 50051
          --> hotel-2                           port 50052
          --> hotel-3 (slow-by-config, for the failure demo)  port 50053
```

Each level only knows the level directly below. Projects share **only `.proto` contracts**.

### Recommended repository layout

```
HAI704I_TP4/
├── pom.xml                  parent: Java 17, imports grpc-bom + protobuf-bom, lists modules
├── contrat-hotel/           hotel.proto  -> generated classes (never versioned)
├── contrat-agence/          agence.proto -> generated classes
├── hotel/                   depends on contrat-hotel ONLY
├── agence/                  depends on contrat-hotel (client) AND contrat-agence (server)
├── comparateur/             depends on contrat-agence ONLY
├── config/                  hotel-1.yml, hotel-2.yml, agence-a.yml, ... (ports, rates, secrets)
├── scripts/                 lancer-hotel.sh, lancer-agence.sh, ... (optional helpers)
├── releves/                 Postman exports/screenshots: A0, A3, A4, A7
├── docs/                    contrat-A1.md (original!), journal.md, ia.md
├── .gitignore               target/, donnees/, *.mv.db, IDE folders
└── README.md
```

Why **two contract modules** instead of one: it makes "the comparator references no hotel class" a **compile-time guarantee**, not a promise. If `comparateur/pom.xml` doesn't depend on `contrat-hotel`, it physically can't import hotel classes.

Why a separate contract module at all: the generated stubs have to be built once and consumed by several processes. The generation (`protobuf-maven-plugin`) lives only in the contract modules, which copy the plugin block from the example `pom.xml`.

**Spring Boot or not?** Both are allowed.
- **Option A (recommended):** hotel = Spring Boot 4.1.3 + `spring-boot-starter-grpc-server` + Data JPA + H2 (config, repositories, transactions for free; follow Annex 2). Agency and comparator = plain grpc-java exactly like `bonjour-grpc` (simple, fewer moving parts).
- **Option B:** everything in plain grpc-java, with JPA bootstrapped by hand. More code, so I don't recommend it.

### Rules for every phase

- Commit at the end of each phase (`git tag etape-A3`).
- Take the **Postman relevé at the moment it works** (A0, A3, A4, A7), not at the end.
- Add 5-10 lines to `docs/journal.md`: what you decided, what broke, how you fixed it. This is raw material for the report (synthesis + critical review) and the AI-usage section.

---

### Phase 0 · A0: See a gRPC service answer

**Do**
1. `mvn clean verify`, then `mvn -q exec:java@serveur`, and call it from `mvn -q exec:java@client`.
2. Postman → New → **gRPC**, `localhost:50051`, TLS **off**, "Use server reflection".
3. Run the README table: `Saluer` OK / empty (`INVALID_ARGUMENT`), `SaluerPlusieursFois` (5 messages, 1 per second) / `nombre: 50` (`INVALID_ARGUMENT`).
4. Repeat on `grpcb.in:443` (TLS on): `DummyUnary`, `DummyServerStream`, `SpecificError` for `INVALID_ARGUMENT`, `NOT_FOUND`, `UNAVAILABLE`.
5. Turn TLS off on grpcb.in and read the error.
6. Write 5 lines comparing with your SOAP/WSDL (TP2) and REST: where was the contract, how did you get it, what did the tool show on the wire, how were errors signalled?

**Done when**: you can say what in Postman comes from the **contract** (reflection: method and message shapes) and what comes from the **call** (payload, status); and why disabling TLS gives a *transport* error, not a *service* error.

**Relevé**: save the screenshots in `releves/A0/`.

---

### Phase 1 · A1: The hotel contract, on paper first

No Java. Output: `docs/contrat-A1.md` + `hotel.proto` that compiles. **Keep the original version** for the report, and note what implementation later forced you to change.

**Write down, with a justification for each:**
- Protobuf package (versioned `v1`) vs Java package: what each is for.
- Each method: purpose, communication mode, why that mode.
- Why each method has its own request/response messages (so you can evolve one method without touching the others).
- Per field: type, number, explicit presence (`optional`) needed or not.
- Representation of **price, date, stay, photo** (see Part 3.1).
- What does **not** travel in messages (base price, agency secret, internal DB ids) and why.
- Metadata table, status table, replay mechanism (Part 3.2-3.3).

**Done when**: `protoc` compiles it through Maven, and for every status in your table you can say why it isn't its neighbour (e.g. `NOT_FOUND` vs `FAILED_PRECONDITION`).

---

### Phase 2 · Skeleton: everything builds, nothing works yet

1. Parent `pom.xml` + `contrat-hotel` + `contrat-agence` (the latter can be nearly empty for now) + empty `hotel`, `agence`, `comparateur` modules.
2. `mvn clean verify` from the root must be green, and generated classes must appear under `target/` of the contract modules only.
3. Check `.gitignore`: no `target/`, no generated code, no DB files.

**Pitfalls**: building from the root (`mvn -pl hotel -am ...`) resolves the contract modules; running inside `hotel/` alone fails unless you `mvn install -DskipTests` first. On Windows, keep the path short (protoc limit, noted in the example README).

---

### Phase 3 · A2: Hotel service: search, consult, photo

1. `HotelService extends HotelGrpc.HotelImplBase`.
2. Hotel data (rooms, base prices, photo files, partner agencies) from **config**, not code, so two hotels = two config files, **no recompilation**. Port, hotel id and display name also come from config.
3. Reflection enabled (`ProtoReflectionServiceV1`, or the Spring starter's equivalent).
4. `Rechercher`: stay + optional max price → hotel info + offers. **No match ⇒ `OK` with an empty list.**
5. `ConsulterOffre`: found, or `NOT_FOUND`.
6. `ObtenirPhoto`: `bytes` + media type. Add a client-side snippet that writes the bytes to a file and opens it.
7. Add a `latence-artificielle-ms` config property now (used for the A4 "slow hotel" demo).
8. Tests with the in-process pattern (copy `ServiceAccueilTest`).

**Done when**: 2 hotels run on 2 ports with different data; Postman discovers both via reflection; a search returns offers, another returns an empty list without error; unknown offer → the status in your A1 table; the photo opens.

---

### Phase 4 · A3: Identity, partner rates, booking, replay

1. **Interceptor** that copies `x-agence-id` / `x-agence-secret` from call metadata into a `Context` (Part 3.4). The service then reads them.
2. Unknown agency or wrong secret → `UNAUTHENTICATED`. Known agency but not allowed for this operation → `PERMISSION_DENIED`.
3. **Price = base × agency rate**. Two agencies ⇒ two prices for the same room. Base price never leaves the hotel.
4. Agency ids, secrets and rates live in the hotel's **config**.
5. `Reserver` returns a reference or: `NOT_FOUND` (offer), `FAILED_PRECONDITION` (room taken for overlapping nights), `INVALID_ARGUMENT` (bad dates, impossible guest count).
6. **Idempotent replay**: the request carries `cle_idempotence`. Same agency + same key + same content ⇒ same reference, no second booking (Part 3.3).
7. JPA/H2 in **file mode** (`jdbc:h2:file:./donnees/hotel-<id>`), one file per hotel. Reservations **and** replay keys persist across restarts.
8. Tests: wrong secret, price differs by agency, double booking refused, replay returns the same reference.

**Done when**: unknown agency refused; two agencies two prices; booking returns a reference; replay returns the same one; taken room refused; **restart the hotel**, the reservation and replay key are still there.

**Relevé**: Postman, each case with its metadata and status → `releves/A3/`.

---

### Phase 5 · A4: The agency as a client of hotels

1. Agency has its **own project**, a list of hotels (host:port + the credentials it uses with each) in **config**.
2. `HotelClient` = the **only** class that touches gRPC stubs. It owns one `ManagedChannel` per hotel (created once, closed at shutdown) and a **deadline on every call**. It returns domain results (a small `ResultatHotel` = offers or a named failure), never raw exceptions.
3. Translate statuses into the agency's vocabulary: business refusal ≠ hotel down (`UNAVAILABLE`) ≠ hotel slow (`DEADLINE_EXCEEDED`).
4. Fan out to hotels **in parallel** (Part 3.5), collect results, return offers plus the named list of failures with causes.
5. Test with 3 hotels: normal, slow (above your deadline), stopped.

**Done when**: with one hotel dead and one slow, the agency answers promptly, gives the healthy hotel's offers, and says which hotels failed and why. No stack traces, no infinite wait.

**Forbidden**: channel per call, call without deadline, `Thread.sleep` to "wait for the server", a client layer that hides statuses from the caller.

**Relevé** → `releves/A4/`.

---

### Phase 6 · A5: The agency as a server (streaming)

1. `agence.proto` is its **own** contract: it does not import the hotel proto (the comparator must not need hotel classes).
2. `Rechercher` = **server stream**: send each offer as soon as its hotel has answered; don't wait for the slowest.
3. How the comparator learns which hotels failed: pick one design and justify it. Recommended: a `oneof` event in the stream (Part 3.6).
4. If the comparator cancels (or its deadline expires), the agency notices (`isCancelled()`) and stops sending and cancels pending hotel calls.
5. `Reserver` through the agency forwards the request **and the replay key unchanged** down to the hotel.
6. Offer ids stay unique at agency level even if two hotels both use id `1` (e.g. composite `hotel_id` + `offre_id`).
7. Same hotel code, but run **two agencies** with different identity/secret/rate.

**Done when**: with a slow hotel, the comparator receives the other hotels' offers **first**; it knows which hotel failed; cancelling on the comparator side stops the agency's sending (visible in the agency log); a booking replayed from the comparator creates no duplicate at the hotel.

---

### Phase 7 · A6: Comparator + CLI + tests

1. Layers: `cli` → `ComparateurService` (business: merge, sort, replay logic) → `AgenceClient` (the only gRPC code, translates statuses). **The CLI builds no gRPC message and knows no status.**
2. Query **at least 2 agencies concurrently**, print offers as they arrive, then a final ranking by price.
3. One agency down ⇒ the rest is still returned and the missing agency is named.
4. CLI journey: search → view an offer + its photo → book → get the reference. When a booking times out, "retry" reuses the **same** key.
5. Tests: pure business logic without network + at least one gRPC service via in-process stub.

**Done when**: ≥2 hotels, ≥2 agencies and the comparator all run as separate processes; same room at two prices; stopping an agency doesn't stop the comparator; the full CLI journey works; `mvn clean verify` passes.

---

### Phase 8 · A7: Evolve the contract

1. **Before changing anything**, copy the built agency jar (e.g. into `releves/A7/agence-v1.jar`) so you have a "pre-change" agency.
2. Add one field to the hotel offer (e.g. `bool petit_dejeuner_inclus = <next free number>`). Rebuild **only the hotel**. Query it with the old agency. Nothing breaks: the old agency ignores the unknown field.
3. On a **copy**, change an existing field's number, then its type; observe what happens. Dangerous case: wrong-but-valid data, no visible error (e.g. a number reused for a different meaning).
4. Write the evolution rules (Part 3.7).

**Relevé** → `releves/A7/`.

---

### Phase 9 · Deliverables

| Deliverable | Content |
|---|---|
| `Compte-Rendu.pdf` | Title page (both members, student numbers, UE HAI704I, teacher Bachar Rima, year), TOC, intro, **A1 contract as originally written + two tables**, per-step decisions, A0 comparison with SOAP/REST, diagrams (sequence for unary call and for the stream; deployment diagram with ports), relevés commented, synthesis, critical review, **AI-usage section (A.12)**, references. The four decisions to discuss explicitly: price/date/photo representation; status per refusal; replay without side effects; what the stream brings the comparator. |
| `README.pdf` | JDK + Maven versions, structure, what is generated and where, build commands in order, start order and ports, running several hotels/agencies (incl. a slow one), where to configure hotels/agencies/secrets/rates, CLI usage, Postman usage, resetting the DB, dev environment used. |
| `video/` | Screen recording of the running app, **not slides**: start 2 hotels → 2 agencies → comparator; search with offers streaming in; same room at two prices; business refusal + wrong secret; one hotel off/slow; replay without duplicate; stop/restart a hotel and the bookings survive; clean shutdown. |
| Source zip | No `target/`, no generated code, no `.mv.db`, no jars. `NOM1_NOM2_HAI704I_TP4.zip`. |

**Final checklist** (from the subject §6): A0-A7 checkpoints passed · ≥2 hotels, ≥2 agencies, comparator in separate processes · no cross-project class references · no hand-edited or versioned generated code · one terminal event per call, no `UNKNOWN` leaks · deadline on every client call, channels created once and closed · empty search = empty list · wrong secret refused and books nothing · replay creates no duplicate (from agency **and** comparator) · dead/slow hotel doesn't fail the search and is named · JPA/H2 survives restart · no payment data/real secrets anywhere · relevés A0/A3/A4/A7 included and commented · correct Moodle space for your parcours (GL/IASD vs ICO).

### Phase 10 · Bonuses (only if everything above works; +3 cap)
B: client or bidirectional stream with a real domain need (+1) · C: interceptors for identity, correlation id, and deadline propagation across 3 levels (+0.5) · D: TLS on agency→hotel with a self-made certificate, **no private key in git** (+0.5) · E: GUI reusing the client layer, no gRPC calls in event handlers (+1).

---

## Part 3. Design cheat-sheet (starting points to challenge)

### 3.1 Hotel contract sketch

```proto
syntax = "proto3";
package hai704i.hotel.v1;
option java_multiple_files = true;
option java_package = "hai704i.hotel.contrat";

service Hotel {
  rpc Rechercher(RechercherRequete)       returns (RechercherReponse);
  rpc ConsulterOffre(ConsulterOffreRequete) returns (ConsulterOffreReponse);
  rpc ObtenirPhoto(ObtenirPhotoRequete)   returns (ObtenirPhotoReponse);
  rpc Reserver(ReserverRequete)           returns (ReserverReponse);
}

message Date     { int32 annee = 1; int32 mois = 2; int32 jour = 3; }
message Sejour   { Date arrivee = 1; Date depart = 2; int32 nb_personnes = 3; }
message Prix     { int64 centimes = 1; string devise = 2; }
message Adresse  { string pays = 1; string ville = 2; string rue = 3; string numero = 4; }
message InfoHotel{ string hotel_id = 1; string nom = 2; Adresse adresse = 3; int32 etoiles = 4; }
message Offre    { string offre_id = 1; string type_chambre = 2; int32 nb_lits = 3; Prix prix_sejour = 4; }
message Personne { string nom = 1; string prenom = 2; }

message RechercherRequete  { Sejour sejour = 1; optional int64 prix_max_centimes = 2; }
message RechercherReponse  { InfoHotel hotel = 1; repeated Offre offres = 2; }
message ConsulterOffreRequete  { string offre_id = 1; Sejour sejour = 2; }
message ConsulterOffreReponse  { InfoHotel hotel = 1; Offre offre = 2; }
message ObtenirPhotoRequete    { string offre_id = 1; }
message ObtenirPhotoReponse    { bytes contenu = 1; string type_media = 2; }
message ReserverRequete  { string offre_id = 1; Sejour sejour = 2; Personne personne_principale = 3;
                           string cle_idempotence = 4; }
message ReserverReponse  { string reference = 1; Prix prix_total = 2; }
```

The reasoning to be able to defend:

- **Price = `int64` cents + currency**, never `float`/`double` (binary floating point can't represent 0.1 exactly; money must add up).
- **`optional` on `prix_max_centimes`**: in proto3 a plain `0` is indistinguishable from "not set". "No limit" and "max 0" are different requests.
- **Dates**: a calendar date has no time zone, so `google.protobuf.Timestamp` (an instant) is the wrong type. Own `Date` message (type-checked) or an ISO-8601 string `"2027-03-14"` (simple, readable in Postman, but validated by hand). Pick one and justify.
- **Photo**: `bytes` + `type_media`. Base64 inside a `string` would inflate it by about a third and lose typing. Postman shows base64 only because **JSON** has no bytes type; on the wire it is raw bytes. A separate `ObtenirPhoto` keeps search responses small and fetches the image only for the chosen offer. Mind gRPC's default 4 MB max message size.
- **Offer id**: simplest is stateless: `offre_id` = room id, with the stay re-sent on `ConsulterOffre`/`Reserver`. Alternative: store offers with a TTL (more state, more failure modes).
- **Not in messages**: base price, agency secret (metadata), DB ids.

### 3.2 Metadata and status tables

**Metadata** (not in messages, because it concerns *who is calling*, not business data, and it lets an interceptor handle it later):

| Key | Content |
|---|---|
| `x-agence-id` | agency identifier |
| `x-agence-secret` | shared secret (plaintext on the wire without TLS; say so in the report) |

Metadata keys are lowercase ASCII.

**Status table** (situation → status → client action):

| Situation | Status | What the client does |
|---|---|---|
| Agency absent from metadata / wrong secret | `UNAUTHENTICATED` | no retry; config incident |
| Known agency, not allowed for this operation | `PERMISSION_DENIED` | no retry; business refusal |
| Inconsistent dates, bad guest count | `INVALID_ARGUMENT` | fix the request, no retry |
| Unknown offer | `NOT_FOUND` | tell the user it doesn't exist |
| Room already taken for those nights | `FAILED_PRECONDITION` | offer other rooms; retrying is pointless |
| Replay key reused with a **different** request | `INVALID_ARGUMENT` | programming error on the caller side |
| Hotel unreachable | `UNAVAILABLE` (from transport) | name hotel as down; reads may be retried later |
| Hotel too slow | `DEADLINE_EXCEEDED` | name hotel as slow; for a booking, replay with the **same** key |
| Unexpected bug | `INTERNAL` | log it; never let it surface as `UNKNOWN` |
| Search with no match | **`OK` + empty list** | not an error |

Justify the near-misses: `FAILED_PRECONDITION` (state must change first) vs `ABORTED` (concurrency conflict, retry at a higher level) vs `ALREADY_EXISTS` (the *reservation* doesn't exist; the *room* is taken). `UNAUTHENTICATED` (who are you?) vs `PERMISSION_DENIED` (I know you, but no).

### 3.3 Idempotent booking

- The caller (the comparator, per booking *intent*) generates a UUID `cle_idempotence` and reuses it on every retry of that same intent. The agency forwards it **unchanged**.
- The hotel stores `(agence_id, cle_idempotence)` with the reservation and a fingerprint of the request, under a **unique constraint**.
- On `Reserver`: if the key exists and the request matches → return the stored reference. If it exists with different content → `INVALID_ARGUMENT`. Otherwise check overlap, insert, return.
- Make it race-safe: one `@Transactional` method + the unique constraint, so two simultaneous identical calls can't both insert.
- Overlap test for a room: an existing booking overlaps when `existing.arrivee < new.depart AND existing.depart > new.arrivee`.
- Only retry non-idempotent calls **because** this mechanism exists. Reads can be retried freely.

### 3.4 Reading metadata in grpc-java

Service methods do **not** receive headers. You need a `ServerInterceptor` that reads `Metadata`, puts the values into an `io.grpc.Context` (via `Contexts.interceptCall`), and the service reads that `Context.Key`. (Bonus C then moves the *check itself* into the interceptor, so the service sees only authenticated calls.) On the client side, attach with `MetadataUtils.newAttachHeadersInterceptor(metadata)` on the stub.

### 3.5 Fan-out with partial failure (agency pattern)

`StreamObserver` is **not thread-safe**. Never let several threads call `onNext` on the same one. Let a single thread write:

```java
ExecutorService pool = Executors.newFixedThreadPool(hotels.size());
CompletionService<ResultatHotel> cs = new ExecutorCompletionService<>(pool);
List<Future<ResultatHotel>> futures = hotels.stream()
        .map(h -> cs.submit(() -> h.rechercher(sejour)))   // deadline lives inside HotelClient
        .toList();

ServerCallStreamObserver<EvenementRecherche> flux = (ServerCallStreamObserver<>) reponse;
for (int i = 0; i < hotels.size(); i++) {
    ResultatHotel r;
    do {
        if (flux.isCancelled()) { futures.forEach(f -> f.cancel(true)); return; }
        r = cs.poll(100, TimeUnit.MILLISECONDS);   // wake up regularly to check for cancellation
    } while (r == null);
    // send each offer, or one "echec" event naming the hotel and the cause
}
flux.onCompleted();
```

The comparator does the same idea in mirror: one thread per agency reading its iterator and pushing events into a `BlockingQueue`; the main thread drains the queue, prints as events arrive, and sorts at the end.

### 3.6 How the agency tells the comparator about failed hotels

| Design | Verdict |
|---|---|
| `oneof` event in the stream: `offre` / `echec_hotel` / (optional) `fin` | **Recommended.** Visible in Postman, typed, arrives in order with the offers. |
| Failures in trailing metadata | Easy to lose, invisible in many tools, only at the end. |
| Fail the whole call if any hotel fails | Contradicts the "partial result" requirement. |

### 3.7 Contract evolution rules (A7)

- Only **add** fields, with a **new, never-used number**.
- **Never renumber**, never change a field's type. A removed field's number goes into `reserved` so nobody reuses it.
- Don't change the meaning of an existing field.
- Breaking change ⇒ new package `v2` served **alongside** `v1`.
- Why adding is safe: unknown fields are skipped (kept as unknown) by older readers. Why renumbering is dangerous: the bytes are still *valid*, so the old reader decodes them as the wrong field, often with **no error at all**.

---

## Part 4. Working with Claude Code

### 4.1 Why this order matters for your grade

The subject allows AI use but grades **understanding, coherence between report/code/video, and an honest declaration**, not whether you used it. So: **you own the design decisions (A1), Claude Code does the typing, you review it.** Concretely:
- Write or approve the A1 contract yourself before any code. It is the centrepiece of the report.
- After each phase, ask Claude Code to explain what it wrote, then try to explain it back. If you can't, you can't defend it in the video.
- Log your AI use as you go (`docs/ia.md`: tool, task, what you changed or rejected, how you verified). It makes section A.12 trivial to write.

### 4.2 Setup (10 minutes, saves hours)

1. `git init`, create the layout from Part 2.
2. Put the teacher's example in the repo as **read-only reference**: unzip it to `reference/bonjour-grpc/` (and Annex 2's `employe-grpc-demo` there too, since it has the Spring Boot + JPA + interceptor patterns I couldn't see).
3. Put the subject at `docs/sujet.md` and this roadmap at `docs/ROADMAP.md`.
4. Create a **`CLAUDE.md`** at the repo root (template in Appendix A). Claude Code reads it automatically each session, so your constraints don't have to be repeated.
5. Start Claude Code in the repo root.

### 4.3 How to prompt for fast, working code

| Principle | Why it works |
|---|---|
| **One phase per prompt** (A2, then A3, ...), never "build everything" | Big prompts produce big, unreviewable diffs and compound errors. |
| **Point at the pattern**: "follow the structure of `reference/bonjour-grpc`" | It copies the right idioms (single terminal event, deadlines, in-process tests). |
| **State the acceptance criteria** = the subject's *point de contrôle* | It knows what "done" means and can test against it. |
| **Make it verify**: "run `mvn clean verify`; if anything fails, fix and re-run until green; show me the output" | Turns "plausible code" into "code that builds". |
| **Give constraints as negatives too**: no channel per call, no call without deadline, no `Thread.sleep`, don't edit generated code | These are exactly the traps the grader looks for. |
| **Use plan mode first** for each phase (Shift+Tab to cycle modes) | You read and fix the plan *before* code exists. Cheap to correct. |
| **Ask for the "why"** in short comments on non-obvious decisions | Matches how you learn best, and feeds the report. |
| **`/clear` between phases**, and reference files with `@path` | Keeps context lean; `CLAUDE.md` carries the standing rules. |
| **Commit after each green phase** | Easy rollback when a later step goes wrong. |

### 4.4 The loop for each phase

1. **Plan**: paste the phase prompt in plan mode, review, correct.
2. **Build**: let it implement + tests.
3. **Verify**: it runs `mvn clean verify`; you run the real processes and the Postman scenario yourself.
4. **Understand**: "Explain the control flow of `Reserver` and where the replay is decided."
5. **Attack**: "Review this as a strict teacher against the A3 checkpoint. List anything that would lose points."
6. **Record**: Postman relevé, `journal.md`, `ia.md`, commit + tag.

---

## Appendix A · `CLAUDE.md` template

```markdown
# HAI704I TP4: gRPC hotels / agencies / comparator

## Goal
Distributed booking app in gRPC Java. Subject: docs/sujet.md. Plan: docs/ROADMAP.md.
Reference pattern: reference/bonjour-grpc (plain grpc-java) and reference/employe-grpc-demo (Spring Boot + JPA).

## Stack (do not change versions)
Java 17, Maven 3.9, grpc-java 1.84.1, protobuf 4.36.2,
io.github.ascopes:protobuf-maven-plugin 5.1.12, Spring Boot 4.1.3 (hotel module only), H2 file DB, JUnit.

## Layout
contrat-hotel/, contrat-agence/ (only .proto + generation), hotel/, agence/, comparateur/.
hotel depends on contrat-hotel only. comparateur depends on contrat-agence only.
agence depends on both. Separate processes; share contracts only, never business code or DB.

## Hard rules
- NEVER edit or commit generated classes (target/). Always regenerate through Maven.
- Every service method ends with exactly ONE of onCompleted()/onError(), and returns right after onError.
- Never let an exception escape as UNKNOWN. Map to a deliberate Status (table in docs/contrat-A1.md).
- Client: one ManagedChannel per target, created once, closed at shutdown. A deadline on EVERY call.
  No Thread.sleep to "wait for the server".
- gRPC code lives in a dedicated client layer. CLI and business classes never build proto messages
  and never see Status.
- StreamObserver is not thread-safe: only one thread writes to it.
- Streaming handlers check isCancelled() and stop when the caller leaves.
- Money = int64 cents + currency (never float). Empty search = OK + empty list, not an error.
- Agency id/secret/rates/hotel lists come from config files, never hard-coded. No payment data, no real secrets.
- Booking is idempotent via cle_idempotence carried in the message; key + reservation persisted in H2.

## Naming and style
French domain names, as in the example (Requete, Reponse, Sejour, Offre...).
Short comments explaining WHY a decision was made, not what the line does.

## Commands
mvn clean verify                      # from root: generate, compile, test everything
mvn -pl hotel -am verify              # one module + its contract dependencies
(see README for start commands, ports and config files)

## Workflow
Work one phase at a time (A2, A3, ...). After each: run mvn clean verify, summarise what changed,
and list anything still unverified. Do not start the next phase unprompted.
```

---

## Appendix B · Prompt templates

**Kickoff (plan mode)**
```
Read docs/sujet.md, docs/ROADMAP.md and CLAUDE.md, then study reference/bonjour-grpc.
Propose the multi-module Maven skeleton (parent + contrat-hotel + contrat-agence + hotel + agence
+ comparateur) following the roadmap's Phase 2. Don't write business code yet.
Acceptance: `mvn clean verify` is green from the root; generated classes exist only in the contract
modules' target/; .gitignore excludes target/, donnees/ and *.mv.db. Show me the plan first.
```

**A1 (you lead; use it as a sparring partner)**
```
Here is my draft hotel.proto and my status table: [paste].
Critique it against the A1.1/A1.2 requirements of docs/sujet.md. For each field type and each
status, tell me the strongest argument against my choice. Don't rewrite it; list issues only.
```

**A2: hotel service**
```
Implement Phase 3 (A2) from docs/ROADMAP.md in the hotel module, using my contract in
contrat-hotel/hotel.proto. Follow reference/employe-grpc-demo for Spring Boot + gRPC starter structure.
Requirements: port, hotel id and data come from a per-hotel config file; reflection on; search returns an empty list when
nothing matches; unknown offer -> NOT_FOUND; ObtenirPhoto returns bytes + media type; add a
latence-artificielle-ms property; in-process gRPC tests like ServiceAccueilTest.
Verify: run `mvn -pl hotel -am verify` until green, then start two hotels on 50051/50052 with different
config and show me the commands. Add short WHY comments on non-obvious choices.
```

**A3: identity, rates, booking**
```
Implement Phase 4 (A3). A ServerInterceptor copies x-agence-id / x-agence-secret into a Context key.
Wrong/missing secret -> UNAUTHENTICATED; known but unauthorised agency -> PERMISSION_DENIED.
Price = base * agency rate from config; base price never in a message.
Reserver: idempotent via cle_idempotence stored with (agence_id) under a unique constraint, in a
@Transactional method; overlap check; statuses exactly as in docs/contrat-A1.md.
H2 in file mode, one file per hotel. Tests: wrong secret, two prices, double booking refused,
replay returns same reference, data survives a context restart.
Run mvn verify until green and explain the replay flow step by step afterwards.
```

**A4 + A5: agency**
```
Implement Phases 5-6 in the agence module (plain grpc-java, no Spring).
HotelClient is the only class touching stubs: one channel per hotel from config, deadline on every call,
returns ResultatHotel (offers or named failure) and maps UNAVAILABLE / DEADLINE_EXCEEDED / business
statuses. Fan out in parallel with an ExecutorCompletionService; a single thread writes to the
ServerCallStreamObserver; poll with a timeout so isCancelled() is checked; cancel pending futures on
cancel. Agency contract (contrat-agence) is independent of the hotel proto and streams a oneof
{offre | echec_hotel}. Offer ids are composite so two hotels can't clash.
Reserver forwards cle_idempotence unchanged. Add tests with fake hotels (fast / slow / down).
```

**A6: comparator**
```
Implement Phase 7: comparateur module with layers cli -> ComparateurService -> AgenceClient.
Only AgenceClient imports generated classes or Status. Query 2+ agencies concurrently, print offers as they
arrive, then rank by price; an unreachable agency is named, not fatal. CLI journey: search, view
offer + photo, book (generate the key once per intent, reuse it on retry), print the reference.
Add unit tests without network and one in-process gRPC test.
```

**Review / debugging**
```
Act as a strict grader of HAI704I TP4 using the barème in docs/sujet.md. Review the repository
against the A<N> checkpoint and the final checklist. List what would lose points, ranked by points at stake.
```
```
This fails: [paste the exact error and the command]. Before changing code, tell me the 3 most likely causes
and how to tell them apart (the example README's pitfalls: URL instead of host:port, short Windows paths,
unreleased contract modules). Then fix the right one.
```

**Report helpers (for you to edit, not to submit as-is)**
```
From docs/journal.md and git log, draft a synthesis (what works / what doesn't / difficulties) and a
critical-review section (improvements for robustness, tests, maintainability). I will rewrite it in my own words.
```
