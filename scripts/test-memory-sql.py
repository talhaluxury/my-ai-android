#!/usr/bin/env python3
"""
Host test (no Android needed) for the Room layer of the memory system, run against real SQLite.

What it checks:
  1. The v1 -> v2 migration statements (extracted from AppDatabase.kt) apply to a v1 database, keep existing rows,
     and give every column the entity classes in Entities.kt declare (names + NOT NULL).
  2. EVERY @Query in Daos.kt is valid SQL for the v2 schema (prepared with EXPLAIN).
  3. The new search / summary / clear / edit queries behave correctly on sample data.

The v1 DDL below is a hand reconstruction of what Room generates for the v1 entities (schemas/1.json was never
committed), so this does not replace Room's own runtime schema validation on a device.
"""
import re, sqlite3, sys, pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
DB = ROOT / "core/database/src/main/kotlin/com/myai/core/database"
failures = []


def check(name, cond, detail=""):
    print(("PASS " if cond else "FAIL ") + name + ("" if cond else f"  -> {detail}"))
    if not cond:
        failures.append(name)


def kt_string(expr):
    """Evaluate a Kotlin '"a" + "b"' expression of plain string literals."""
    parts = re.findall(r'"((?:[^"\\]|\\.)*)"', expr, re.S)
    out = "".join(parts)
    return out.replace('\\"', '"').replace("\\\\", "\\").replace("\\n", "\n")


V1 = """
CREATE TABLE conversations (id TEXT NOT NULL, title TEXT NOT NULL, modelId TEXT, systemPrompt TEXT,
  pinned INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, archived INTEGER NOT NULL,
  PRIMARY KEY(id));
CREATE INDEX index_conversations_pinned_updatedAt ON conversations (pinned, updatedAt);
CREATE TABLE messages (id TEXT NOT NULL, conversationId TEXT NOT NULL, role TEXT NOT NULL, content TEXT NOT NULL,
  status TEXT NOT NULL, modelId TEXT, lang TEXT NOT NULL, promptTokens INTEGER, completionTokens INTEGER,
  tokensPerSec REAL, errorMessage TEXT, createdAt INTEGER NOT NULL, PRIMARY KEY(id),
  FOREIGN KEY(conversationId) REFERENCES conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE);
CREATE INDEX index_messages_conversationId_createdAt ON messages (conversationId, createdAt);
CREATE TABLE attachments (id TEXT NOT NULL, messageId TEXT NOT NULL, type TEXT NOT NULL, localPath TEXT NOT NULL,
  mimeType TEXT NOT NULL, width INTEGER NOT NULL, height INTEGER NOT NULL, PRIMARY KEY(id),
  FOREIGN KEY(messageId) REFERENCES messages(id) ON UPDATE NO ACTION ON DELETE CASCADE);
CREATE INDEX index_attachments_messageId ON attachments (messageId);
CREATE TABLE models (id TEXT NOT NULL, displayName TEXT NOT NULL, source TEXT NOT NULL, filePath TEXT, mmprojPath TEXT,
  sizeBytes INTEGER, quantization TEXT, contextLength INTEGER NOT NULL, supportsImages INTEGER NOT NULL,
  languageNotes TEXT, license TEXT, providerId TEXT, remoteModelName TEXT, sha256 TEXT, PRIMARY KEY(id));
CREATE TABLE providers (id TEXT NOT NULL, name TEXT NOT NULL, baseUrl TEXT NOT NULL, authType TEXT NOT NULL,
  secretAlias TEXT, PRIMARY KEY(id));
CREATE TABLE memory_facts (id TEXT NOT NULL, content TEXT NOT NULL, sourceMessageId TEXT, enabled INTEGER NOT NULL,
  createdAt INTEGER NOT NULL, PRIMARY KEY(id));
"""

db = sqlite3.connect(":memory:")
db.execute("PRAGMA foreign_keys = ON")
db.executescript(V1)
db.execute("INSERT INTO conversations VALUES ('c1','Trip plan',NULL,NULL,0,1,1,0)")
db.execute("INSERT INTO conversations VALUES ('c2','Cooking',NULL,NULL,1,2,2,0)")
db.execute("INSERT INTO messages VALUES ('m1','c1','USER','Plan a trip to Hunza in 50% budget','COMPLETE',NULL,'EN',NULL,NULL,NULL,NULL,10)")
db.execute("INSERT INTO messages VALUES ('m2','c2','USER','How long to boil an egg_roll?','COMPLETE',NULL,'EN',NULL,NULL,NULL,NULL,20)")
db.execute("INSERT INTO attachments VALUES ('a1','m1','IMAGE','/x/y.jpg','image/jpeg',1,1)")
db.execute("INSERT INTO memory_facts VALUES ('f1','I prefer Roman Urdu',NULL,1,5)")

# 1. migration ------------------------------------------------------------------------------------------------
app = (DB / "AppDatabase.kt").read_text()
block = re.search(r"MIGRATION_1_2_SQL: List<String> = listOf\((.*?)\n\)", app, re.S).group(1)
stmts = re.findall(r'"((?:[^"\\]|\\.)*)"', block)
check("migration has statements", len(stmts) == 3, str(stmts))
for s in stmts:
    db.execute(s)
check("existing conversations survive", db.execute("SELECT COUNT(*) FROM conversations").fetchone()[0] == 2)
check("existing messages survive", db.execute("SELECT COUNT(*) FROM messages").fetchone()[0] == 2)
check("existing fact survives with updatedAt default 0",
      db.execute("SELECT updatedAt FROM memory_facts WHERE id='f1'").fetchone()[0] == 0)
check("conversations.summarizedUpTo defaults to 0",
      db.execute("SELECT summarizedUpTo FROM conversations WHERE id='c1'").fetchone()[0] == 0)
check("conversations.summary defaults to NULL",
      db.execute("SELECT summary FROM conversations WHERE id='c1'").fetchone()[0] is None)

ent = (DB / "Entities.kt").read_text()
def entity_fields(cls):
    body = re.search(r"data class %s\((.*?)\n\)" % cls, ent, re.S).group(1)
    fields = {}
    for line in body.splitlines():
        m = re.match(r"\s*(?:@\w+(?:\([^)]*\))?\s+)*val (\w+): ([\w?]+)(.*)", line)
        if m:
            fields[m.group(1)] = (m.group(2).endswith("?"))
    return fields
for table, cls in (("conversations", "ConversationEntity"), ("memory_facts", "MemoryFactEntity")):
    cols = {r[1]: r[3] == 0 for r in db.execute(f"PRAGMA table_info({table})")}  # name -> nullable
    f = entity_fields(cls)
    check(f"{table}: column names match {cls}", set(cols) == set(f), f"{set(cols) ^ set(f)}")
    check(f"{table}: nullability matches {cls}", all(cols[k] == f[k] for k in f if k in cols),
          str({k: (cols[k], f[k]) for k in f if k in cols and cols[k] != f[k]}))

# 2. every @Query is valid ---------------------------------------------------------------------------------------
dao = (DB / "Daos.kt").read_text()
queries = [kt_string(m) for m in re.findall(r"@Query\((.*?)\)\s*\n\s*(?:abstract |open )?(?:suspend )?fun", dao, re.S)]
check("found the @Query annotations", len(queries) >= 25, str(len(queries)))
for q in queries:
    names = set(re.findall(r":(\w+)", q))
    try:
        db.execute("EXPLAIN " + q, {n: "" for n in names})
        ok, err = True, ""
    except Exception as e:
        ok, err = False, str(e)
    check("valid SQL: " + q[:60].replace("\n", " ") + "...", ok, err)

# 3. behaviour --------------------------------------------------------------------------------------------------
def esc(t): return t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
def q(prefix):
    return next(x for x in queries if x.startswith(prefix))
search = q("SELECT * FROM conversations WHERE archived = 0 AND (title LIKE")
hits = lambda text: [r[0] for r in db.execute(search, {"q": esc(text)})]
check("search finds by title", hits("trip") == ["c1"], str(hits("trip")))
check("search finds by message text", hits("hunza") == ["c1"])
check("literal % is not a wildcard", hits("50%") == ["c1"] and hits("%") == ["c1"], str(hits("%")))
check("literal _ is not a wildcard", hits("egg_roll") == ["c2"] and hits("egg_r_ll") == [], str(hits("egg_r_ll")))
check("pinned chat sorts first", [r[0] for r in db.execute(search, {"q": ""})] == ["c2", "c1"])

snip = q("SELECT m.conversationId AS conversationId")
rows = db.execute(snip, {"q": esc("hunza"), "raw": "hunza", "limit": 10}).fetchall()
check("snippet query returns title + excerpt", rows and rows[0][0] == "c1" and rows[0][1] == "Trip plan" and "Hunza" in rows[0][2], str(rows))
db.execute("INSERT INTO messages VALUES ('m3','c1','USER',?, 'COMPLETE',NULL,'EN',NULL,NULL,NULL,NULL,30)", ("x" * 5000 + " needle " + "y" * 5000,))
rows = db.execute(snip, {"q": esc("needle"), "raw": "needle", "limit": 10}).fetchall()
check("excerpt is cut inside SQL (<= 200 chars) around the match", rows and len(rows[0][2]) <= 200 and "needle" in rows[0][2], str(len(rows[0][2])) if rows else "no rows")

db.execute(q("UPDATE conversations SET summary"), {"id": "c1", "summary": "User: hi", "upTo": 99})
check("setSummary stores digest", db.execute("SELECT summary, summarizedUpTo FROM conversations WHERE id='c1'").fetchone() == ("User: hi", 99))
db.execute(q("UPDATE memory_facts SET content"), {"id": "f1", "content": "I prefer English", "now": 7})
check("edit fact updates text + timestamp", db.execute("SELECT content, updatedAt FROM memory_facts WHERE id='f1'").fetchone() == ("I prefer English", 7))
same = q("SELECT COUNT(*) FROM memory_facts WHERE lower")
check("duplicate check is case-insensitive", db.execute(same, {"content": "i PREFER english", "exceptId": ""}).fetchone()[0] == 1)
check("duplicate check ignores the fact being edited", db.execute(same, {"content": "i PREFER english", "exceptId": "f1"}).fetchone()[0] == 0)

db.execute(q("DELETE FROM messages WHERE conversationId = :cid"), {"cid": "c1"})
check("clear removes that chat's messages only",
      db.execute("SELECT COUNT(*) FROM messages WHERE conversationId='c1'").fetchone()[0] == 0 and
      db.execute("SELECT COUNT(*) FROM messages WHERE conversationId='c2'").fetchone()[0] == 1)
check("clear cascades attachments", db.execute("SELECT COUNT(*) FROM attachments").fetchone()[0] == 0)
check("clear keeps the conversation row", db.execute("SELECT COUNT(*) FROM conversations WHERE id='c1'").fetchone()[0] == 1)

print()
print("ALL PASSED" if not failures else f"{len(failures)} FAILED: {failures}")
sys.exit(1 if failures else 0)
