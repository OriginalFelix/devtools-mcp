# DevTools MCP

Desktop-Anwendung (Spring Boot 4 + JavaFX 25, Java 25), die einen lokalen **MCP-Server** bereitstellt.
LLM-Clients (Claude Code, Claude Desktop, Cursor, VS Code, Hermes …) erhalten darüber Werkzeuge für den
Entwickleralltag. Alles wird in der Oberfläche konfiguriert; neue Werkzeuge lassen sich mit einer Klasse ergänzen.

JVM-Diagnose, Flight Recorder, async-profiler, VisualVM und der Debugger kommen aus dem SDK
[performance-mcp](https://github.com/OriginalFelix/performance-mcp) (Git-Submodule, auch als eigenständiger MCP-Server
nutzbar); der SQL-Proxy und die Auswertung von p6spy-Protokollen aus [sqlproxy](https://github.com/OriginalFelix/sqlproxy)
(Git-Submodule, auch als eigenständige Anwendung mit Oberfläche nutzbar); devtools-mcp ergänzt Einstellungen,
Berechtigungen und Oberfläche. Klonen mit
`git clone --recurse-submodules`.

| Modul | Tools |
|---|---|
| **Git** (JGit; Netzwerk über installiertes git) | `git_list_repositories` (inkl. Worktrees als `<repo>/<ordner>`), `git_status` (inkl. laufendem Merge/Rebase), `git_log` (auch `contentChange` wie `git log -S`), `git_diff`, `git_show_commit`, `git_branches`, `git_tags`, `git_remotes`, `git_stash_list`, `git_reflog`, `git_compare` (merge-base, voraus/zurück, Commits je Seite), `git_grep`, `git_blame`, `git_file_at_revision` · schreibend (Standard an): `git_create_branch`, `git_checkout`, `git_rename_branch`, `git_stage`, `git_unstage`, `git_commit`, `git_reset` (soft/mixed), `git_stash` (push/apply/pop), `git_tag` · eigener Schalter (Standard an): `git_cherry_pick` (Commits oder Bereiche `a..b`, Herkunftsvermerk wie `-x`, nur stagen wie `-n`, Merge-Commits mit `mainline` wie `-m`; inkl. `git_continue`/`git_abort`) · je Schalter (Standard aus): Remote-Abgleich `git_fetch`, `git_pull` (ff-only/rebase/merge), `git_push` (nie Force, nie auf „Nie pushen auf“, Standard main/master) · Integrieren `git_merge`, `git_rebase`, `git_revert`, `git_continue`, `git_abort` · Verwerfen `git_restore`, `git_reset mode=hard`, `git_delete_branch`, `git_delete_tag`, `git_stash_drop` |
| **SonarQube** / SonarCloud | `sonar_list_projects`, `sonar_quality_gate`, `sonar_issues`, `sonar_issue_detail`, `sonar_rule`, `sonar_measures`, `sonar_hotspots`, `sonar_source` |
| **Sentry** (sentry.io oder selbst betrieben) | `sentry_list_projects`, `sentry_issues` (Sentry-Suchsyntax, Sortierung, Zeitraum, Cursor), `sentry_issue_detail` (Issue mit letztem Event: Ausnahmekette mit Stacktrace – eigener Code markiert, mit Quelltextzeile –, Request, Tags, letzte Breadcrumbs); nur lesend, Token mit `event:read`, `project:read`, `org:read` (Modul Standard: aus) |
| **Build** (Gradle/Maven) | `build_list_projects`, `build_run`, `build_test`, `build_test_report` |
| **Code-Graph** (alle Sprachen, tree-sitter) | `graph_build`, `graph_branches`, `graph_report`, `graph_find`, `graph_files`, `graph_read`, `graph_explain`, `graph_neighbors`, `graph_path`, `graph_query`, `graph_cypher`, `graph_dynamic` – je Projekt und Git-Branch in der Graph-Storage des Backends (ArcadeDB, eingebettet oder extern) oder als Datei im Projekt (Standard: aus) |
| **JVM-Diagnose** (jcmd) | `jvm_processes`, `jvm_info`, `jvm_threads` (inkl. Deadlock-Erkennung), `jvm_heap`, `jvm_native_memory` · invasiv: `jvm_heap_dump`, `jvm_gc_run`, `jvm_jcmd` (Allowlist) |
| **Flight Recorder** | `jfr_record`, `jfr_start`, `jfr_status`, `jfr_dump`, `jfr_stop`, `jfr_analyze` (cpu/allocation/gc/locks/io/exceptions/threads), `jfr_flamegraph` |
| **async-profiler** 4.5 | `asprof_profile`, `asprof_start`, `asprof_stop`, `asprof_status` – Linux/macOS nativ, unter Windows für JVMs in Docker/Podman-Containern (Standard: aus) |
| **VisualVM** | `visualvm_heap_analyze` (Heap-Engine: Histogramm, Retained Size, Pfad zur GC-Wurzel), `visualvm_sample_cpu` (JMX-Sampler, `.nps`-Snapshot), `visualvm_open`, `visualvm_open_file` (externe VisualVM-GUI) |
| **Decompiler** (Vineflower, Fernflower-Fork) | `decompile_class` (Quelltext einer Klasse inkl. verschachtelter Klassen, seitenweise), `decompile_find` (Fundstellen im JDK und in Maven-/Gradle-Cache mit Version), `decompile_list` (Klassen eines JARs, Klassenverzeichnisses oder JDK-Moduls) |
| **OpenRewrite** (Formatierung) | `rewrite_run` (formatiert die gestagten bzw. angegebenen Java-Dateien mit den in der App gewählten Regeln – Imports, Einrückung, Leerzeichen, Leerzeilen, Umbrüche – und stagt sie neu; die KI ruft es laut Server-Instructions vor jedem Commit auf; `dryRun` zeigt nur den Diff). Zu jeder gewählten Regel zeigt die App ein Vorher/Nachher-Beispiel |
| **Debugger** (JDI) | `debug_attach`, `debug_sessions`, `debug_detach`, `debug_set_breakpoint`, `debug_clear_breakpoint`, `debug_wait_for_break`, `debug_threads`, `debug_stack`, `debug_variables`, `debug_step`, `debug_resume` (Standard: aus) |
| **Container (OCI)** | lesend: `container_runtimes`, `container_list`, `container_inspect` (Geheimnisse maskiert), `container_logs`, `container_stats`, `container_top`, `container_diff`, `container_images`, `container_networks`, `container_volumes` · je Schalter (Standard aus): `container_exec`, `container_start`/`stop`/`restart`, `container_copy_from`/`copy_to`, `container_run`, `container_pull`, `container_rm`, `container_rmi`, `container_compose_up`/`down`/`restart` · mit Compose-Projekten: `container_compose_projects`/`ps`/`logs`/`config` |
| **Tickets** (Jira, GitHub, GitLab, YouTrack, OpenProject; erweiterbar per ServiceLoader) | `ticket_providers`, `ticket_boards`, `ticket_board` (Board nach Spalten: Jira-Sprint/Kanban, GitHub Project, GitLab-Issue-Board, YouTrack-Agile-Board, OpenProject-Board), `ticket_search`, `ticket_get` (Titel, Status, Zuständige, Beschreibung, Kommentare), `ticket_status` (mehrere Tickets), `ticket_links`, `ticket_transitions`, `ticket_worklogs` (gebuchte Zeiten mit Summe) · je Schalter (Standard aus): `ticket_comment`, `ticket_transition`, `ticket_assign`, `ticket_update`, `ticket_create`, `ticket_link`/`ticket_unlink` (Tickets verknüpfen), `ticket_log_time` (Zeit buchen), `ticket_delete_comment`/`ticket_delete` (standardmäßig nur selbst angelegte), `ticket_classify` (Pre-Classifier: Komplexität einschätzen, Modell für die Umsetzung empfehlen), einschränkbar auf Projekte (Modul Standard: aus) |
| **Pull Requests** (GitHub, GitLab, Bitbucket Cloud/Data Center; erweiterbar per ServiceLoader) | `pr_providers`, `pr_list`, `pr_get` (Branches, Reviewer, Freigaben, Merge-Status, CI-Checks, Beschreibung), `pr_diff`, `pr_comments` (Threads mit ID, Datei/Zeile bzw. ganze Datei, offen/erledigt, Integrationen gekennzeichnet), `pr_insights` (Berichte von Integrationen mit Befunden) · je Schalter (Standard aus): `pr_create`/`pr_create_draft`/`pr_mark_ready`/`pr_update`, `pr_comment`/`pr_reply`, `pr_resolve`, `pr_approve`/`pr_changes_required`, `pr_merge`, `pr_decline`/`pr_delete_branch` (ablehnen, Remote-Branch löschen; nie Standard-Branch), `pr_push` (Feature-Branch per installiertem `git`, nie Force/Standard-Branch), einschränkbar auf Repositories; Server und Repository aus dem Remote des lokalen Repositories (Modul Standard: aus) |
| **CI/CD** (Jenkins, GitLab CI/CD, GitHub Actions; erweiterbar per ServiceLoader) | `ci_providers`, `ci_list` (Builds/Pipelines/Läufe nach Status, Branch, Workflow), `ci_get` (Status, Branch, Commit, Auslöser, Dauer, Parameter, Jobs/Stages mit fehlgeschlagenen Schritten), `ci_log` (Log eines Jobs, ohne Angabe der erste fehlgeschlagene; letzte Zeilen oder `grep`), `ci_workflows` (startbare Jenkins-Jobs, GitHub-Workflows) · je Schalter (Standard aus): `ci_start` (Branch, Parameter/Variablen/Inputs), `ci_cancel`, `ci_retry` (nur fehlgeschlagene Jobs oder ganzer Lauf), einschränkbar auf Projekte; System und Projekt aus dem Remote des lokalen Repositories (Jenkins über eine Job-Zuordnung) (Modul Standard: aus) |
| **SSH** (JSch) | `ssh_connections`, `ssh_disconnect`, `ssh_list_dir`, `ssh_read_file` · je Schalter: `ssh_exec` und interaktive Shells `ssh_shell_open`/`exec`/`read`/`send`/`close` (Standard an), `ssh_write_file`, `ssh_upload`/`ssh_download`, `ssh_sudo` (Standard aus) – für in der App hinterlegte Verbindungen (Name, Host, Port, Benutzer, Passwort oder Schlüsseldatei; Modul Standard: aus) |
| **Browser** (Selenium WebDriver 4.51: Chrome, Firefox, Edge, Safari, Brave/Vivaldi/Opera/LibreWolf …, Selenium Grid) | lesend: `browser_sessions`, `browser_screenshot` (als Bild: Ausschnitt, Element oder ganze Seite), `browser_read_page` (bedienbare Elemente bzw. Seitenstruktur mit Referenzen `[e12]`), `browser_text`, `browser_find`, `browser_console`, `browser_network` (über WebDriver BiDi) · steuernd: `browser_open` (optional headless, Grid oder an laufenden Chrome/Edge anhängen), `browser_close`, `browser_navigate`, `browser_tabs`, `browser_resize`, `browser_wait`, `browser_dialog` · Schalter (Standard an): `browser_click`, `browser_type`, `browser_key`, `browser_select`, `browser_hover`, `browser_scroll`, `browser_drag` · Schalter (Standard aus): `browser_execute_js`, `browser_upload` – Treiber über Selenium Manager, erlaubte/gesperrte Hosts (siehe [Browser](#browser-selenium)) (Modul Standard: aus) |
| **IDE** (IntelliJ IDEA, PyCharm, WebStorm, Rider, CLion, GoLand, Android Studio, VS Code, VSCodium, Cursor, Eclipse, NetBeans, Visual Studio, Xcode; erweiterbar per ServiceLoader) | `ide_providers` (aktive IDEs, gefundene Installation, was jede kann), `ide_open_project`, `ide_close_project`, `ide_show` (dem Nutzer eine Code-Stelle zeigen: Datei, Zeile, Spalte), `ide_diff` (zwei Dateien im Vergleich), mit dem [IDE-Plugin](#ide-plugin-editor-und-cursor-der-ki) auch `ide_editor` (geöffnete Datei, Cursor, Markierung) und `ide_cursor` (eigener Cursor der KI, Änderungen live) – nur in freigegebenen Projekten; IDE je Aufruf, als Standard oder automatisch nach Spuren im Projekt (`.idea`, `.vscode`, `*.sln` …) (siehe [IDE](#ide-serviceloader)) (Modul Standard: aus) |
| **Datenbanken (JDBC)** (PostgreSQL, MySQL/MariaDB, SQL Server, Oracle, DB2, H2, SQLite … – jede Datenbank mit JDBC-Treiber) | Struktur: `jdbc_connections`, `jdbc_databases` (Kataloge, Schemas), `jdbc_tables`, `jdbc_describe` (Spalten, Primär-/Fremdschlüssel, Indizes), `jdbc_disconnect` · je Schalter: `jdbc_query` (lesen, Standard an), `jdbc_insert`, `jdbc_update`, `jdbc_delete`, `jdbc_ddl` (CREATE/ALTER/DROP/TRUNCATE), `jdbc_execute` (beliebiges SQL) (Standard aus) – für in der App hinterlegte Verbindungen (Name, JDBC-URL, Benutzer, Passwort), Zugriff je Verbindung deckelbar; Treiber automatisch per Maven (Modul Standard: aus) |
| **Datenbank-Branches** (Dolt, Doltgres, Doltlite) | `dolt_status`, `dolt_sync` – beim Wechsel des Git-Branches eines eingetragenen Arbeitsverzeichnisses (git_checkout, IDE, Shell) wird der gleichnamige Datenbank-Branch ausgecheckt und bei Bedarf angelegt; Änderungen stehen im Ergebnis der git_*-Tools (Modul Standard: aus) |
| **SQL-Protokoll** (p6spy) | `p6spy_statements` (ausgeführte Statements mit Zeit, Dauer, Kategorie, Connection und eingesetzten Werten; filterbar nach Mindestdauer, Text, Kategorie, Connection), `p6spy_analyze` (teuerste Statements gruppiert nach SQL ohne Werte, N+1-Verdacht), `p6spy_proxy_start`/`p6spy_proxy_stop` (SQL-Proxy vor einer beliebigen Datenbank, ohne p6spy in der Anwendung) – liest `spy.log` aus freigegebenen Verzeichnissen, mit `since` nur das seit dem letzten Aufruf Protokollierte (siehe [SQL-Protokoll](#sql-protokoll-p6spy)) (Modul Standard: aus) |
| **HTTP-Proxy** (Mitschnitt & Mocks) | `http_proxy_start`/`http_proxy_stop` (lokaler HTTP(S)-Proxy wie Fiddler, HTTPS über eine eigene CA entschlüsselt; liefert Umgebungsvariablen und JVM-Optionen für den Prozess), `http_traffic` (Mitschnitt, filterbar, mit `since`), `http_exchange` (Header und Bodies einer Anfrage), `http_analyze` (Endpunkte nach Dauer, Fehler, Wiederholungen, N+1-Verdacht), `http_mock_add`/`http_mock_remove` (feste Antworten statt Weiterleitung, auch verzögert oder begrenzt oft), `http_ca_trust` (CA in den Vertrauensspeicher des Benutzers ein-/austragen); mit `system=true` als System-Proxy wie Fiddler, nur für ausgewählte Hosts (siehe [HTTP-Proxy](#http-proxy-mitschnitt--mocks)) (Modul Standard: aus) |
| **Chat** (Matrix, Microsoft Teams; erweiterbar per ServiceLoader) | `chat_conversations`, `chat_send` (Markdown, Antwort/Thread), `chat_ask` (Frage stellen und auf die Antwort warten), `chat_receive` (neue Nachrichten/Anweisungen seit dem letzten Abruf, optional wartend, aus allen aktiven Systemen), `chat_history`, `chat_react`, `chat_login` (Teams: Anmeldung im Browser per Device Code) – beschränkbar auf Räume/Chats und freigegebene Absender (Modul Standard: aus) |
| **Mail** (IMAP, Angus Mail) | `mail_accounts`, `mail_folders` (freigegebene Ordner mit Anzahl gesamt/ungelesen), `mail_list` (neueste zuerst, Filter Text/Absender/Betreff/ungelesen/seit), `mail_read` (Kopf, Text – HTML als Text –, Anhänge; markiert nicht als gelesen), `mail_receive` (neue Mails der überwachten Ordner, optional wartend) · je Schalter (Standard aus): `mail_mark` (gelesen/markiert), `mail_move` (in freigegebene Ordner, nie endgültig löschen), `mail_draft` (Entwurf, auch als Antwort), `mail_send` (SMTP, auch als Antwort; Rückfrage beim Nutzer, erlaubte Empfänger, Grenze pro Stunde) · `mail_login` (Exchange Online: Anmeldung im Browser) – Konten ganz oder nur einzelne Ordner freigeben, Anmeldung per Passwort oder **Exchange Online / Microsoft 365 (OAuth2)**; **neue Mails stoßen das LLM an**: per IMAP IDLE überwacht, gemeldet über den stdio-Proxy (Channel) an Claude Code, per „Befehl bei neuer E-Mail“ (z.B. `claude -p`) und über `mail_receive`; für Plugins als `MailAccountProvider` (Modul Standard: aus) |
| **Agent-Cockpit** (Agent Client Protocol) | keine Tools – Umschalter oben rechts zwischen klassischem **MCP**-Modus und **Cockpit**: Agenten über ACP steuern – **Claude Code eingebaut in reinem Java** (steuert die `claude`-CLI direkt über stream-json, ohne Node oder Adapter; Freigaben über `--permission-prompt-tool stdio`) und beliebige weitere ACP-Agenten über stdio (Befehl + Argumente je Agent, z.B. Gemini CLI mit `--experimental-acp`), je Session Modell, Effort und Arbeitsverzeichnis – in Git-Repositories auf Wunsch im **eigenen Worktree** (`<repo>/.claude/worktrees/<branch>`, beim Entfernen der Session optional aufgeräumt, ohne `--force`), Verlauf, Freigabe-Dialoge (`session/request_permission`: einmal, immer in dieser Session, dauerhaft im Projekt oder ablehnen), Abbrechen, Beenden und **Stage View** wie in Jenkins: je Prompt-Lauf eine Zeile, je Werkzeugart (read, search, fetch, think, edit, delete, move, execute, other) Dauer, Anzahl und Status, darüber der Durchschnitt. Die Sessions bekommen diesen MCP-Server automatisch (HTTP, sonst die stdio-Bridge) (Modul Standard: an) |
| **Modellwahl** | `classify_task` – Pre-Classifier für beliebige Aufgaben (Feature, Bugfix, Analyse, Text …): Komplexität einschätzen, Modell für die Umsetzung empfehlen (einfach → Haiku, normal → Sonnet, komplex → Opus) – über das LLM des aufrufenden Clients (MCP-Sampling bzw. Prompt zum Selbst-Ausführen, kein API-Key) oder die Claude API mit Claude Opus 5.5; Einstellungen auch für `ticket_classify` (Modul Standard: aus) |
| **Entscheidungen (System One)** (lokal, reines Java) | `decide_run` (typisierte Entscheidung: je Feld ein Wert aus dem Schema mit Wahrscheinlichkeiten – `choice`, `score`, `boolean`, `multi`), `decide_batch` (bis 100 Eingaben, Map-Reduce), `decide_feedback` (richtige Antwort melden: Beispiel + Kalibrierung), `decide_tasks`, `decide_task_save` (wiederkehrende Entscheidungen als Aufgabe), `decide_status` · Schalter (Standard aus): `decide_task_delete` – gerechnet mit [Laya](https://github.com/NandhaKishorM/laya) (Encoder, Apache-2.0) in reinem Java auf der CPU, optional zusätzlich mit einem LLM im GGUF-Format; ohne API und ohne native Bibliotheken (siehe [Entscheidungen](#entscheidungen-system-one--typisierte-entscheidungen-lokal)) (Modul Standard: aus) |
| **Berechtigungen** | lesend: `permissions_overview` (Module, Schalter, abgeschaltete Tools; mit `module` je Schalter die Tools, die er freischaltet, und die Einstellungen ohne Geheimnisse), `permissions_check` (Tool oder Pfad: erlaubt? sonst was fehlt) · Schalter (Standard an): `permissions_request` – fragt den Nutzer per MCP-Elicitation oder Dialog der App und erteilt erst nach Zustimmung; vom Administrator Gesperrtes bleibt gesperrt (Modul Standard: an) |
| **Projekte** (Team-Server) | `projects_list` – eigene und freigegebene Projekte vom Team-Server mit Zugriff, lokalem Verzeichnis, Sonar-Schlüssel und Ticket-Projekt; Verwaltung und Freigaben in der Web-UI des Servers (Modul Standard: an) |
| **Maven-Artefakte** | `maven_latest_version` (neueste Release-/Vorabversion, Update-Einschätzung nach SemVer), `maven_artifact_info` (POM inkl. Parent: Lizenz, SCM, Java-Ziel, Relocation, Abhängigkeiten), `maven_breaking_changes` (API-Vergleich der JARs, POM-Änderungen, Breaking-Hinweise aus GitHub-Releases) – Maven Central oder eigener Mirror (Modul Standard: an) |
| **Skills** (Spring Data JPA, Standard H2) | registrierte Abläufe je Aufgabentyp (z.B. `ticket-review`): `skills_list`, `skills_view`, `skills_history` · schreibend (Standard an): `skills_create`, `skills_patch`, `skills_update`, `skills_write_file`, `skills_remove_file` · Selbstverbesserung: `skills_review` (Tool und MCP-Prompt) · Teilen (Standard an): `skills_share` · Schalter (Standard aus): `skills_delete` |
| **Memories** (Speicher wählbar: Datenbank – Spring Data JPA, Standard H2 –, lokales Verzeichnis oder Git-Repository nur für Memories, auch für mehrere Benutzer: `<md5(benutzer)>/<projekt>/` mit `project.idx` (JSON-Metadaten), `<id>.md` (Langtext) und Anhängen, `user.idx` und `root.idx` als Übersicht (`root.idx` ordnet Benutzer ihrem Hash-Ordner zu), `global/` für geteilte und `.local/` für temporäre Memories (nie committet); Commit+Push auf `main` nach jeder Änderung, fetch/pull vor der Suche, Konflikte werden ohne Verlust zusammengeführt) | frühere Aktionen (was getan, entschieden, herausgefunden wurde): `memories_search`, `memories_view`, `memories_history` (Änderungsverlauf, nur Speicher git) · schreibend (Standard an): `memories_save`, `memories_update`, `memories_attach_file`, `memories_remove_file` · Teilen (Standard an): `memories_share` · Schalter (Standard aus): `memories_delete` · Typ dauerhaft, temporär oder **Rückruf** (`INVOCATION`) |
| **Rückrufe** (Invocations) | lang laufende Aktion fertig → das LLM bekommt Ergebnis und hinterlegte Memory (Typ `INVOCATION`) per Channel, auch in einer später gestarteten Sitzung; danach wird die Memory gelöscht: `invocations_list`, `invocations_cancel` (siehe [Rückrufe](#rückrufe--ergebnis-lang-laufender-aktionen-an-das-llm)) |
| **Kooperation** (MQTT 5, z.B. HiveMQ) | Austausch zwischen Claude-Instanzen auf verschiedenen Rechnern – anderer Nutzer oder eigenes weiteres Gerät: `share_peers`, `share_send` (Notiz, Memories, Skills, Dateien; Rückfrage bei Nutzer 1), `share_inbox`, `share_view`, `share_accept` (Rückfrage bei Nutzer 2), `share_decline` – über den Broker des Backends (HiveMQ CE im Team-Server bzw. eingebetteten Backend, Anmeldung mit dem Benutzerkonto, Absender geprüft) oder einen eigenen, optional Ende-zu-Ende verschlüsselt, neue Angebote und Antworten als Rückruf per Channel (siehe [Kooperation](#kooperation-zwischen-instanzen-und-geräten)) (Modul Standard: aus) |
| **Skripte** (Groovy 5 oder Java per `javac`) | `scripts_list`, `scripts_view` (Quelltext, Historie, ohne Namen die Referenz) · je Schalter (Standard aus): `scripts_save`, `scripts_delete` – jedes Skript wird zur Laufzeit ein eigenes Modul mit Tools `<skript>_*`, gespeichert im Backend (siehe [Skripte](#skripte--eigene-tools-zur-laufzeit)) |

Das Modul **Java-Grundeinstellungen** hat keine eigenen Tools, es liefert JDK, Ablageordner, Prozessfilter
und JMX-Ziele für alle Performance-Module. Container-Laufzeit und freigegebene Container kommen aus dem
Container-Modul (ältere Einstellungen werden beim ersten Start übernommen).

Das Modul **Freigaben** hat ebenfalls keine eigenen Tools. *Für alle Tools freigegeben* nimmt Verzeichnisse oder
Sammelordner auf, die Git, Build, Code-Graph, Pull Requests und Compose zusätzlich zu ihren eigenen Listen bekommen –
jedes Modul übernimmt, was zu ihm passt (Git-Repositories, Gradle-/Maven-Projekte …). Der Schalter *Beschränkung
aufheben* lässt die Tools jeden absoluten Pfad verwenden (aufgelöst zum nächsten passenden Verzeichnis darüber, z.B.
dem Repository); nur lesend freigegebene Projekte des Team-Servers und die Schalter der Module gelten weiter.

Das Modul **Kennzeichnung** hat ebenfalls keine eigenen Tools. Sein *Text* (Standard `🤖 Generated with
{AI_MODEL_NAME}`) steht unter jedem Kommentar, jeder Antwort und jeder Beschreibung, die ein KI-Client über die Tools
veröffentlicht: `pr_comment`, `pr_reply`, `pr_create`, `pr_create_draft`, `pr_update`, `ticket_comment`, `ticket_transition … comment=`,
`ticket_create`, `ticket_update`. `{AI_MODEL_NAME}` wird durch den Modellnamen ersetzt, den das LLM im Parameter
`aiModel` mitgibt – fehlt er, durch den Namen des MCP-Clients (z.B. „Claude Code“). Steht schon eine Kennzeichnung
nach derselben Vorlage am Textende (etwa „🤖 Generated with [Claude Code](…)“ vom Client selbst), wird sie ersetzt statt
verdoppelt. *Kennzeichnung anhängen* schaltet sie ab; *Eigene Kennzeichnung* in den Modulen Tickets und Pull Requests
ersetzt sie dort.

Das Modul **Zugangsdaten** hat ebenfalls keine eigenen Tools. Wie beim Git Credential Manager werden Tokens und
Passwörter dort einmal je Server hinterlegt (Name, URL, optional Benutzer, Token/Passwort, Beschreibung) statt in jedem
Modul erneut: Bleibt das Token- bzw. Passwortfeld eines Moduls leer, setzt die App beim Bauen der Tools (und beim
*Verbindung testen*) das des Eintrags ein, dessen URL zur Server-URL des Moduls passt – ist auch der Benutzer leer,
zusätzlich dessen Benutzer (z.B. die E-Mail zum Jira-Cloud-Token). Ein GitHub-Token unter `https://github.com` gilt so
für Tickets, Pull Requests, CI und die Release Notes im Maven-Modul zugleich. Zuordnung:

* Schema und Port müssen stimmen, der Host gleich oder eine Subdomain sein (`https://github.com` gilt auch für
  `https://api.github.com`), der Pfad des Eintrags ein Präfix (`https://gitlab.firma.de/gruppe`). Der genaueste Eintrag
  gewinnt: gleicher Host vor Subdomain, dann längerer Pfad, dann der weiter oben.
* Ein eigenes Geheimnis im Modul hat immer Vorrang; ins Modul kopiert wird nichts. Das Formular zeigt in einem leeren
  Feld, welcher Eintrag greift („leer = aus Zugangsdaten „GitHub““).
* Gilt für Tickets, Pull Requests, CI/CD, Chat (Matrix), SonarQube, Sentry, Maven (Repository und GitHub) und Modellwahl
  (Claude API: `https://api.anthropic.com`, solange keine eigene API-URL gesetzt ist) – nicht für Verbindungslisten
  (SSH, JDBC, Dolt, Mail), die je Eintrag eigene Zugangsdaten haben.
* **Ablage:** je Benutzer in der Core-Datenbank des Backends (eingebettet oder Team-Server), Tabelle `credential`, das
  Geheimnis je Eintrag mit AES-GCM verschlüsselt (Schlüssel `secret.key` des Backends) – nicht in `settings.json` und
  nicht als Einstellung eines Profils: sie gelten in allen Profilen des Benutzers, Vorgaben des Administrators gibt es
  dafür nicht. Über die API (ab Version 1: `Settings.credentials`, Mutation `saveCredentials`) bekommt nur der Benutzer
  selbst seine Einträge; Änderungen kommen wie Einstellungen sofort bei seinen anderen Desktop-Apps an.
* **Pflege:** in der Desktop-App (Module → Zugangsdaten) oder in der Web-UI des Team-Servers unter *Mein Konto* →
  *Zugangsdaten* (anlegen, bearbeiten, Reihenfolge, löschen; Recht „Eigene Einstellungen“). Die Web-UI zeigt Tokens nur
  maskiert und bekommt sie nie zu sehen – beim Bearbeiten bleibt ein leeres Feld beim bisherigen Token.

#### Anmeldung im Browser (OAuth 2.0 / OpenID Connect)

Statt ein Token von Hand einzutragen, kann sich ein Eintrag im Browser anmelden (*Anmeldung* = `oauth`) – so z.B. das
Modul Pull Requests bei GitHub oder GitLab, ohne persönliches Token. Umgesetzt nach Standard, ohne Bibliothek eines
Anbieters (`shared/oauth/OAuthClient`):

* **Discovery:** Authorization Server Metadata (RFC 8414) unter `/.well-known/oauth-authorization-server`, sonst OpenID
  Connect Discovery (`/.well-known/openid-configuration`) beim *Aussteller* – leer = Herkunft der URL, z.B.
  `https://gitlab.com`; für Keycloak & Co. den Realm angeben (`https://sso.firma.de/realms/dev`). Der in den Metadaten
  genannte Aussteller muss passen. GitHub hat keine Discovery; für github.com und GitHub Enterprise (`…/api/v3`) gelten
  dessen feste Endpunkte.
* **Anmelden:** Device Authorization Grant (RFC 8628), wenn der Server ihn anbietet – die App zeigt Adresse und Code
  und öffnet den Browser; sonst Authorization Code mit PKCE/S256 (RFC 7636) und Rückleitung an
  `http://127.0.0.1:<freier Port>/callback` (RFC 8252, mit `state`). Öffentliche Clients brauchen nur die Client-ID,
  vertrauliche zusätzlich das Client-Geheimnis (`client_secret_post` bzw. `client_secret_basic` laut Metadaten).
* **Ablauf:** Eintrag mit *Anmeldung* `oauth`, *Client-ID* (und ggf. Aussteller, Scopes) speichern, dann unter der
  Aktion **Im Browser anmelden** den Eintrag wählen. Access- und Refresh-Token gehen ins Backend.
* **Erneuern:** Läuft ein Access-Token ab (GitLab: nach 2 Stunden), erneuert es das **Backend** mit dem Refresh-Token
  (RFC 6749 §6) – die Desktop-App stößt das 5 Minuten vorher an (`CredentialRefresher`), der neue Stand kommt wie
  Einstellungen bei allen Desktop-Apps des Benutzers an und die Tools werden neu gebaut. Je Benutzer erneuert das
  Backend nacheinander und nur, was bald abläuft – Server, die Refresh-Tokens bei jeder Verwendung austauschen, melden
  so keine zweite Desktop-App ab. Das Refresh-Token verlässt das Backend nie; der Team-Server muss dafür den
  Autorisierungsserver erreichen. Lehnt der Server ab (`invalid_grant`, steht im Log), neu anmelden.
* **Web-UI:** Einträge mit OAuth lassen sich unter *Mein Konto* einrichten (Ablauf des Tokens sichtbar); angemeldet
  wird in der Desktop-App, weil der Browser des eigenen Rechners die Anmeldung bestätigt.

| Server | App registrieren | Hinweise |
|---|---|---|
| GitHub / GitHub Enterprise | *Settings → Developer settings → OAuth Apps* (bzw. der Organisation), **Enable Device Flow**; Callback-URL beliebig, z.B. `http://127.0.0.1/callback` | Device Flow, kein Client-Geheimnis nötig. Scopes leer = `repo read:org`. Tokens von OAuth-Apps laufen nicht ab. |
| GitLab (ab 17.x mit Device Flow) | *Benutzer- bzw. Gruppeneinstellungen → Applications*, **nicht vertraulich**, Redirect-URI `http://127.0.0.1/callback`, Scope `api` | Discovery über OIDC; Scopes `api`. Ältere Versionen ohne Device Flow melden sich per Authorization Code + PKCE an. |
| Jira Cloud (Atlassian) | *developer.atlassian.com → Console → OAuth 2.0 integration*, Jira-API-Rechte, Callback-URL mit festem Port, z.B. `http://127.0.0.1:53682/callback` | Endpunkte und `audience=api.atlassian.com` sind vorgegeben; **Client-Geheimnis** nötig, in den Optionen `redirect_uri=http://127.0.0.1:53682/callback` (Atlassian vergleicht exakt). Scopes leer = `read:jira-work write:jira-work read:jira-user offline_access`. Das Ticket-Modul ruft dann über `api.atlassian.com/ex/jira/<cloudId>` auf (cloudId aus `accessible-resources`), Links zeigen weiter auf die Site. |
| Jira Data Center (ab 8.22) | *Administration → Anwendungen → Anwendungslinks → Externe Anwendung erstellen (eingehend)*, Redirect-URL mit festem Port | Keine Discovery: in den Optionen `authorization_endpoint=https://jira.firma.de/rest/oauth2/latest/authorize; token_endpoint=https://jira.firma.de/rest/oauth2/latest/token; redirect_uri=http://127.0.0.1:53682/callback`. |
| YouTrack | in JetBrains Hub (*Services*) einen Dienst mit Redirect-URI anlegen | Bietet Hub keine Discovery an, die Endpunkte (`…/hub/api/rest/oauth2/auth`, `…/hub/api/rest/oauth2/token`) in den Optionen angeben. Ungetestet. |
| OpenProject | *Administration → Authentifizierung → OAuth-Anwendungen*, Redirect-URI mit festem Port | In den Optionen `authorization_endpoint=https://op.firma.de/oauth/authorize; token_endpoint=https://op.firma.de/oauth/token; redirect_uri=http://127.0.0.1:53682/callback`. |
| Andere OAuth-/OIDC-Server (Keycloak, Entra ID, …) | öffentlicher Client mit Device Flow oder Redirect-URI `http://127.0.0.1/callback` | Aussteller angeben; Scopes nach dem Ziel-API. |

**OAuth-Optionen** (Spalte *OAuth: Optionen*, `name=wert`, getrennt durch `;`) – nur für Server ohne Discovery oder mit
Besonderheiten: `authorization_endpoint`, `token_endpoint`, `device_authorization_endpoint` wie in den Metadaten nach
RFC 8414 (mit `token_endpoint` entfällt die Discovery), `redirect_uri` für eine feste Rückleitung
`http://127.0.0.1:<port>/…` (manche Server vergleichen die Callback-URL samt Port exakt, obwohl RFC 8252 den Port
freigibt; mit fester Rückleitung meldet sich die App über die Anmeldeseite statt per Device Flow an), alles andere geht
als zusätzlicher Parameter in die Anmeldung (z.B. `prompt=consent`).

**Token als Bearer:** Setzt die App ein OAuth-Access-Token aus den Zugangsdaten ein, legt sie die Markierung
`<schlüssel>@oauth=true` daneben (`CredentialField.oauthKey`). Jira schickt das Token dann als Bearer statt Basic mit
Benutzer, OpenProject als Bearer statt `apikey`; GitHub, GitLab und YouTrack verwenden ohnehin Bearer.

Bitbucket Cloud kennt keinen Device Flow und verlangt vertrauliche Clients, Bitbucket Data Center nur HTTP Access
Tokens – dort bleibt das Token von Hand der einfachere Weg.

### Berechtigungen an das LLM übermitteln

Das Modul **Berechtigungen** zeigt dem LLM, was es darf, und lässt es fehlende Rechte beim Nutzer anfragen:

* `permissions_overview` und `permissions_check` lesen nur: Module an/aus, in der App abgeschaltete Tools, Schalter
  (welcher Schalter welche Tools freischaltet, ermittelt das Modul durch probeweises Bauen der Tools), Einstellungen
  (Geheimnisse nur als gesetzt/leer; Werte per Schalter *Einstellungswerte zeigen* ausblendbar), freigegebene
  Verzeichnisse und Sperren des Administrators.
* `permissions_request` (Schalter *Berechtigungen anfragen erlauben*) bittet um ein Tool, einen Schalter, ein Modul oder
  ein Verzeichnis (unter *Freigaben*). Gefragt wird der Nutzer – je nach *Rückfrage über*: im MCP-Client per
  Elicitation (`elicitation/create`, z.B. Claude Code), sonst bzw. bei `app` als Dialog dieser App (5 Minuten, dann gilt
  es als abgelehnt). Erst nach Zustimmung wird gespeichert, wie beim Speichern im Formular (aktives Profil);
  Einstellungen, die der Administrator gesperrt hat, lehnt das Tool ohne Rückfrage ab. Anfrage und Antwort stehen im
  Tab *Aufrufe*.

### Container-Laufzeiten erweitern (ServiceLoader)

Laufzeiten sind über `modules/container/spi` austauschbar. Die Laufzeiten selbst (`ContainerRuntime`, die CLI-Basis
`CliContainerRuntime`, `DockerRuntime`, `PodmanRuntime`) stammen aus der Bibliothek [Container4J](https://github.com/OriginalFelix/Container4J); der
`ContainerRuntimeProvider` macht eine Laufzeit in der App konfigurierbar. Docker und Podman liefert die App mit; eine
weitere Laufzeit (z.B. nerdctl) braucht nur zwei Dinge:

```java
public class NerdctlRuntimeProvider implements ContainerRuntimeProvider {
    public String id() { return "nerdctl"; }
    public String displayName() { return "nerdctl (containerd)"; }
    public List<ConfigField> configFields() {
        return List.of(ConfigField.of("binary", "Programm", FieldType.STRING).withDefault("nerdctl"));
    }
    public ContainerRuntime create(RuntimeSettings s) {
        // Docker-kompatible CLI -> gemeinsame Basis wiederverwenden
        return new CliContainerRuntime("nerdctl", s.getString("binary", "nerdctl"), List.of()) { };
    }
}
```

und eine Zeile in `src/main/resources/META-INF/services/systems.grebe.devtools.mcp.modules.container.spi.ContainerRuntimeProvider`.
Die UI bietet „nerdctl (containerd)“ dann automatisch in der Auswahl „Aktiv“ an und zeigt, solange die Laufzeit aktiv
ist, ihr Feld „Programm“; die Laufzeit erscheint in `container_runtimes` und ist über den Parameter `runtime` in allen
`container_*`-Tools wählbar. Laufzeiten ohne CLI implementieren
`ContainerRuntime` direkt (z.B. über eine REST-API).

### Ticket-Systeme erweitern (ServiceLoader)

Das Modul **Tickets** arbeitet nach demselben Muster über `modules/ticket/spi`: `TicketProvider` (ID, Felder, Hilfetexte)
erzeugt ein `TicketSystem` mit `boards`, `board`, `search`, `ticket` und optional `ownsKey`. Mitgeliefert sind

| Provider | Anbindung | Board = | Projekt | Schlüssel |
|---|---|---|---|---|
| `jira` | REST v2 + Agile 1.0; Cloud (`/search/jql`, Token-Paging, Basic mit E-Mail+API-Token) oder Data Center (`/search`, PAT als Bearer) | Scrum: aktiver Sprint, Kanban: offen + 14 Tage erledigt; Spalten aus der Board-Konfiguration | `ABC` | `ABC-123`, Browse-URL |
| `github` | REST (Issues, Suche) + GraphQL (Projects v2) | Project, Spalten = Single-Select-Feld `Status` (einstellbar) | `owner/repo` bzw. `owner` | `owner/repo#12`, `#12`, URL |
| `gitlab` | REST v4, Projekt oder Gruppe (automatisch erkannt) | Issue-Board: Open, Label-/Assignee-/Milestone-Listen, Closed | `gruppe/projekt` bzw. `gruppe` | `gruppe/projekt#12`, `#12`, URL |
| `youtrack` | REST `/api` mit Permanent Token (Bearer); Suche in der YouTrack-Suchsprache (`$skip`/`$top`), Custom Fields State/Assignee/Priority/Type, Tags = Labels | Agile Board: aktueller Sprint, Spalten aus den Board-Einstellungen (meist State) | `ABC` | `ABC-123`, Issue-URL |
| `openproject` | API v3 (HAL+JSON) mit API-Schlüssel (Basic `apikey:…`); Filter als JSON, keine Labels | Board (Grid): Spalten = gespeicherte Abfragen in Widget-Reihenfolge | Projekt-Kennung, z.B. `mein-projekt` | `#123`, `123`, Arbeitspaket-URL |

Schreibende Tools erscheinen nur mit ihrem Schalter:

| Schalter | Tool | Jira | GitHub | GitLab | YouTrack | OpenProject |
|---|---|---|---|---|---|---|
| `allowComment` | `ticket_comment` | Kommentar (Wiki-Markup) | Issue-Kommentar | Note | Kommentar (Markdown) | Aktivität mit Kommentar (Markdown) |
| `allowTransition` | `ticket_transition` | Workflow-Übergang, Kommentar im selben Aufruf (`update.comment`, für Validatoren mit Pflichtkommentar) | Schließen mit Grund/Wiedereröffnen, Spalte in jedem Project des Issues | Schließen/Wiedereröffnen, Board-Liste (Listen-Label tauschen) | Wert des State-Felds, als Befehl (`/api/commands`), damit Workflows greifen | Status, die der Workflow erlaubt (Formular-Endpunkt), PATCH mit `lockVersion` |
| `allowAssign` | `ticket_assign` | ein Zuständiger (DC: `name`, Cloud: `accountId`, Suche über zuweisbare Benutzer) | Logins, ignorierte werden gemeldet | Benutzer-IDs, `[0]` = niemand | Assignee-Feld (einfach oder mehrfach), Login/E-Mail/Name | ein Zuständiger aus `available_assignees` |
| `allowEdit` | `ticket_update` | Titel, Beschreibung, Labels; `fields`: weitere Felder per Name oder ID aus der Editmeta (Text, Zahl, Datum, Benutzer, Option, Version, Komponente, Listen als Kommaliste, sonst JSON), leer = leeren | dito, ohne `fields` | dito, ohne `fields` | dito, Labels = Tags (`tag`/`untag`-Befehle) | Titel, Beschreibung (keine Labels) |
| `allowCreate` | `ticket_create` | Issue-Typ (Standard Task, bei Fehler Liste der gültigen); `fields`: weitere Felder per Name oder ID aus dem Create-Screen von Projekt und Typ (Createmeta), umgewandelt wie bei `ticket_update`, im selben Aufruf – für Pflichtfelder wie Komponenten; lehnt Jira ab, nennt die Meldung die fehlenden Pflichtfelder | Issue-Typ der Organisation | `issue_type` | Feld `Type`, Tags und Zuständige danach | Typ des Projekts (bei Fehler Liste der gültigen), sonst Standardtyp |
| `allowLink` | `ticket_link`, `ticket_unlink` | Linktypen der Instanz je Richtung (`blocks`, `is blocked by`, `relates to` …), `POST /issueLink`; entfernen per Link-ID | Parent/Sub-Issue (`sub_issues`), `blocks`/`is blocked by` (Issue-Abhängigkeiten); `ticket_links` zeigt die Abhängigkeiten mit | `relates to`, `blocks`/`is blocked by` (Premium) über `issues/:iid/links` | Linktypen der Instanz (`relates to`, `depends on`, `subtask of` …) als Befehl; entfernen per REST | Beziehungen (`relates to`, `blocks`, `follows`, `part of` …) und Parent/Unteraufgabe (Feld `parent`, PATCH mit `lockVersion`) |
| `allowLogTime` | `ticket_log_time` | Worklog (`timeSpentSeconds`, `started`), Restschätzung wird automatisch reduziert | – (keine Zeiterfassung) | GraphQL `timelogCreate` (nur dort mit Datum) | Arbeitselement mit Dauer in Minuten, optional Work Item Type | Zeiteintrag (`hours` als ISO-Dauer, `spentOn`), optional Aktivität (bei Fehler Liste der erlaubten) |
| `allowDelete` | `ticket_delete_comment`, `ticket_delete` | DELETE, Tickets mit Unteraufgaben werden abgelehnt (`deleteSubtasks=false`) | GraphQL `deleteIssue` (nur Repo-Admins, keine PRs); Kommentar wird vorher dem Issue zugeordnet | DELETE (Owner/Planner, ab 18.10 auch Autor) | DELETE | DELETE, Arbeitspakete mit Unteraufgaben werden abgelehnt (OpenProject löschte sie mit); Kommentare löschen kann die API nicht |

**Nur selbst angelegte löschen** (`deleteOnlyOwn`, Standard an – wie `removeOnlyOwn` beim Container-Modul): gelöscht werden
nur Tickets und Kommentare, die über `ticket_create` bzw. `ticket_comment` (auch der Kommentar von `ticket_transition`)
angelegt wurden. Das Modul merkt sie sich je System **und Instanz** (Server-URL) mit kanonischem Schlüssel in
`~/.devtools-mcp/tickets-own.json`, damit die Zuordnung einen Neustart übersteht; nach dem Löschen wird ausgetragen.
Fremdes wird abgelehnt, bevor ein Request rausgeht. `ticket_get` zeigt die Kommentar-IDs.

`writeProjects` („Schreiben nur in diesen Projekten“) schränkt alle schreibenden Tools ein: ein Eintrag je Zeile,
optional mit System (`jira:ABC`, `github:octo/*`); leer = alle. Geprüft wird das Projekt **aus dem Ticket-Schlüssel**,
nicht der Parameter `project` – `DEF-9` mit `project=ABC` wird abgelehnt, bevor ein Request rausgeht. Ausnahme
OpenProject: Nummern wie `#123` verraten das Projekt nicht, daher wird das Arbeitspaket dafür einmal (lesend) abgerufen
(`openproject:mein-projekt`). Ein Kommentar beim
Statuswechsel (`ticket_transition … comment=`) braucht zusätzlich `allowComment`; Kommentare und Beschreibungen tragen die
Kennzeichnung aus dem Modul **Kennzeichnung** (`commentSuffix` = eigene für Tickets). `ticket_links`, `ticket_transitions` und `ticket_worklogs` sind lesend und immer da.

`ticket_link` verknüpft `key <relation> target` (z.B. `ABC-1 blocks ABC-2`, `#1 Parent #2` = #2 wird Parent von #1);
ohne `relation` listet es die möglichen Arten mit ID, ohne etwas zu ändern. `relation` nimmt Name oder ID, `_`/`-`/Leerzeichen
gelten gleich (`is_blocked_by`). `ticket_unlink` entfernt eine Verknüpfung, wie `ticket_links` sie zeigt – bei mehreren
zwischen denselben Tickets mit `relation`. Die Schreibfreigabe (`writeProjects`) wird für **beide** Tickets geprüft.

`ticket_log_time` nimmt die Dauer als `1h 30m`, `90m`, `1,5h` oder `1:30` (Tage/Wochen werden abgelehnt, weil jedes
System sie anders rechnet; höchstens 24 Stunden je Buchung) und den Tag als `yyyy-MM-dd`, `dd.MM.yyyy`, `heute` oder
`gestern` (Standard heute, Zukunft wird abgelehnt). Systeme, die einen Zeitpunkt verlangen, bekommen für heute „jetzt
minus Dauer“, sonst 9 Uhr in der lokalen Zeitzone.

Provider implementieren Schreiben über `default`-Methoden von `TicketSystem` (`comment`, `transition`, `assign`, `update`,
`create`, `logTime`, `links`, `transitions`, `worklogs`) – was ein Provider nicht kann, meldet das Tool als „nicht unterstützt“; bestehende
Plugin-Provider kompilieren unverändert. Provider können auch aus Plugins kommen (siehe [Plugins](#plugins)).

In der UI wählt „Aktiv“ (Mehrfachauswahl) die Systeme; darunter stehen die Felder und das Standardprojekt des gerade
gewählten aktiven Systems, ein Umschalter wechselt zwischen ihnen. Ohne `provider` wählt das Modul das System, das
den Schlüssel als seinen erkennt (Jira-/YouTrack-Schlüssel, URL seines Hosts), sonst das Standard-System bzw. das
einzige aktive. Sind Jira und YouTrack beide aktiv, ist `ABC-123` mehrdeutig – dann entscheidet das Standard-System oder
der Parameter `provider`. Ein weiteres System (z.B. Redmine) braucht eine `TicketProvider`-Klasse und eine Zeile in
`src/main/resources/META-INF/services/systems.grebe.devtools.mcp.modules.ticket.spi.TicketProvider`; `spi/HttpJson`
(JSON über HTTP mit verständlichen Fehlermeldungen) steht Providern – auch aus Plugins – zur Verfügung. Kommt das Token
aus einer Anmeldung im Browser, steht unter `CredentialField.oauthKey(TOKEN)` der Wert `true` – dann als
`Authorization: Bearer` schicken.

### Modellwahl: Komplexität einschätzen (`classify_task`, `ticket_classify`)

Pre-Classifier vor der Umsetzung. Ergebnis sind Stufe, Sicherheit, Begründung, Faktoren, Risiken, offene Fragen und das
**empfohlene Modell** für die Umsetzung, z.B. als Modell eines Subagenten:

| Stufe | Typisch | Modell (Standard, einstellbar) |
|---|---|---|
| einfach | klar umrissen, wenige Schritte, leicht prüfbar (Texte, Konfiguration, Bugfix mit bekannter Ursache) | `claude-haiku-4-5` |
| normal | mehrere Schritte nach bekannten Mustern (Feature in einem Modul, strukturierte Analyse) | `claude-sonnet-4-5` |
| komplex | modulübergreifend, Architektur, Migrationen, Nebenläufigkeit, Sicherheit, vage Anforderungen, teure Fehler | `claude-opus-5-5` |

* `classify_task` (Modul **Modellwahl**) bewertet eine beliebige Aufgabe: `task` (Beschreibung), optional `title`, `kind`
  (Feature, Analyse, Text …), `scope` (Umfang) und `context` (Projekt, Architektur, Randbedingungen).
* `ticket_classify` (Modul **Tickets**, Schalter „Komplexität einschätzen“) lädt das Ticket selbst: Titel, Beschreibung,
  Typ, Priorität, Status, Labels, Story Points, weitere Felder wie Komponenten, die neuesten 10 Kommentare und die
  Verknüpfungen; `context` ergänzt den Architektur-Kontext aus dem Code. Jira-Story-Points (Custom Field, je Instanz
  andere ID) erkennt das Modul über `/rest/api/2/field`, GitLab liefert das Gewicht, YouTrack und OpenProject ihre Felder.

**Ausführung** (Modul Modellwahl → „Ausführung“):

| Modus | Wer schätzt ein | API-Key |
|---|---|---|
| `client` (Standard) | das LLM des aufrufenden Clients per MCP-Sampling (`sampling/createMessage`, Modellwunsch `claude-opus-5-5` mit höchster Priorität auf Intelligenz – die Wahl trifft der Client, die Ausgabe nennt das tatsächlich verwendete Modell und warnt bei einem anderen). Kann der Client kein Sampling (**Claude Code und Claude Desktop derzeit nicht**), liefert das Tool den fertigen Classifier-Prompt zurück und das aufrufende LLM führt die Einschätzung selbst durch, am besten per Subagent auf Opus | nein |
| `auto` | Sampling, wenn der Client es anbietet, sonst Claude API | für den Rückfall |
| `api` | immer direkt die Claude API mit `claude-opus-5-5` und Structured Output – das einzige Verfahren, das Opus 5.5 garantiert | ja |

Story Points zählen als Hinweis, nicht als Regel; zwischen zwei Stufen wählt der Classifier die höhere. Die Einstellungen
für beide Tools liegen im Modul Modellwahl (Standard aus): Ausführung, „Claude API-Key“ (nur `auto`/`api`; leer =
`ANTHROPIC_API_KEY` bzw. `ant auth login`), optional eine API-URL für ein Gateway, die Gründlichkeit (Effort, nur API,
Standard `high`), die Modelle je Stufe und eigene **Regeln** des Teams (eine je Zeile, z.B. „Änderungen am Lohnmodul sind
immer komplex“), die den allgemeinen Kriterien vorgehen. „Verbindung testen“ prüft im Modus `api`/`auto` Key und Modell,
ohne Token zu verbrauchen.

### Entscheidungen (System One) – typisierte Entscheidungen lokal

Kleine, klar umrissene Entscheidungen über einen Text oder Zustand – Kategorie, Priorität, ja/nein, passende Labels,
Stufe auf einer Skala – ohne API und ohne Textgenerierung: unstrukturierte Eingabe rein, **typisierte Entscheidung mit
Wahrscheinlichkeiten** raus. Die Idee stammt von „System One“-Modellen wie Jev (TypeSafe AI); lokal rechnet das Modul mit
[Laya](https://github.com/NandhaKishorM/laya) (Apache-2.0), einem Encoder (ModernBERT/mmBERT, 322 M Parameter) mit
Entscheidungskopf, trainiert auf kalibrierte Entscheidungen. Das Ergebnis ist immer ein Wert aus dem Schema – es gibt
keine Typfehler und keine erfundenen Werte.

```json
decide_run(input="Seit dem Update stürzt die App beim Speichern ab, bitte sofort beheben!", fields=[
  {"name": "category", "type": "choice", "question": "Um welche Art von Anliegen geht es?",
   "options": ["fehler", "wunsch", "frage"], "descriptions": {"fehler": "etwas funktioniert nicht"}},
  {"name": "urgent", "type": "boolean", "question": "Das Anliegen ist dringend."},
  {"name": "severity", "type": "score", "options": ["gering", "mittel", "hoch", "kritisch"]},
  {"name": "topics", "type": "multi", "options": ["speichern", "anmeldung", "rechnung"]}])
→ {"decisionId": "…", "decisions": {
     "category": {"type": "choice", "value": "fehler", "probabilities": {"fehler": 0.9997, …}, "confidence": 0.9997,
                  "certainty": 0.9975, "engine": "laya", "calibrated": false},
     "urgent":   {"type": "boolean", "value": true, "probability": 0.9346, …},
     "severity": {"type": "score", "value": "mittel", "level": 1, "expected": 1.31, …},
     "topics":   {"type": "multi", "values": ["speichern"], "probabilities": {"speichern": 0.99, …}, …}},
   "uncertain": true, "millis": 420}
```

| Feldtyp | Ergebnis | Hinweis |
|---|---|---|
| `choice` | `value` (eine Option), `probabilities` | `descriptions` je Option machen es deutlich genauer |
| `score` | `value`, `level` (ab 0), `expected` (Erwartungswert), `probabilities` | `options` von niedrig nach hoch |
| `boolean` | `value`, `probability` (für „ja“) | `question` als Aussage formulieren („Der Kunde wurde doppelt belastet.“) |
| `multi` | `values` (alle mit p ≥ 0,5), `probabilities` je Option | je Option eine Ja/Nein-Frage |

`confidence` ist die Wahrscheinlichkeit der Antwort, `certainty` 1 − normierte Entropie; liegt eine Antwort unter der
**Schwelle** (Standard 80 %), steht `uncertain: true` im Ergebnis – das aufrufende LLM prüft dann selbst oder fragt nach.

**Lernen aus Rückmeldungen.** Wiederkehrende Entscheidungen als Aufgabe speichern (`decide_task_save`, Aufruf mit
`task`). Ist die richtige Antwort bekannt, meldet `decide_feedback` sie (mit der `decisionId` oder mit `input` – dann
rechnen alle Modelle neu). Das Modul speichert Eingabe und Antwort als Beispiel und die Roh-Logits der Entscheidung; ab
6 Rückmeldungen je Feld und Modell fittet es eine **Temperatur** (Temperature Scaling, minimale negative
Log-Likelihood) – die ausgelieferten Laya-Checkpoints sind laut ihren Autoren deutlich zu selbstsicher. `decide_tasks`
zeigt je Feld Anzahl, Trefferquote und Temperatur. Ablage: `~/.devtools-mcp/decide/<benutzer/profil>/<aufgabe>.json`.

**Modi** (Einstellung *Modus*, je Aufruf mit `mode` änderbar):

| Modus | Rechnet | Wann |
|---|---|---|
| `laya` (Standard) | nur Laya | empfohlen |
| `hybrid` | Laya; ist eine Antwort unter der Schwelle, bewertet zusätzlich ein LLM die Optionen, beide werden kombiniert (gewichtetes geometrisches Mittel, das Gewicht lernt jede Aufgabe aus Rückmeldungen mit beiden Modellen) | mit einem größeren GGUF-LLM |
| `llm` | nur das LLM | Vergleich, Sonderfälle |

Das LLM generiert nichts: es vergleicht die Logits der Antwort-Tokens (Buchstaben bzw. „Yes“/„No“), gemittelt über
zyklisch vertauschte Optionsreihenfolgen, weil kleine Modelle sonst vor allem die Position wählen. Standard ist
Qwen2.5-0.5B-Instruct (Q8_0, 676 MB); in Messungen auf deutschen Support-Tickets (36 Entscheidungen) lag Laya allein bei
83 %, Qwen2.5-0.5B bei 64 % – `hybrid` lohnt sich daher erst mit einem größeren Modell (Einstellung *LLM (GGUF-URL)*,
unterstützt: `qwen2`, `qwen3`, `llama` in F32/F16/BF16/Q8_0/Q4_0).

**Modelle.** *Laya-Modell* `multilingual` (mmBERT, 100+ Sprachen inkl. Deutsch, 644 MB, Standard), `english`
(ModernBERT-large, 843 MB) oder `typed-decisions` (english, feinjustiert auf vier Workflows). Heruntergeladen wird
einmalig nach `~/.devtools-mcp/models` – über die Aktion **Modelle herunterladen** (lädt, was der Modus braucht) oder
automatisch beim ersten Aufruf (Schalter, Standard aus); Standardquellen sind auf eine Revision gepinnt und
SHA-256-geprüft, für einen Mirror lassen sich die URLs ändern. *Verbindung testen* lädt die Modelle und trifft eine
Probe-Entscheidung.

**Umsetzung.** Alles reines Java ohne native Bibliotheken (wie tree-sitter über Chicory): Modelldateien per mmap
(`safetensors`, GGUF), Gewichte zeilenweise in `float` entpackt, Matrixmultiplikation parallel über alle Kerne.
Tokenizer (BPE mit Metaspace/Byte-Fallback bzw. Byte-Level), ModernBERT-Encoder (RoPE, lokale/globale Attention,
GeGLU), Laya-Kopf und Qwen/Llama-Decoder (GQA, KV-Cache mit gemeinsamem Prompt-Anfang) sind nachgebaut; Tokenizer und
Wahrscheinlichkeiten stimmen mit den Referenzwerten des Laya-Projekts überein (`LayaParityTest`, Abweichung < 0,002).
Mit `--add-modules jdk.incubator.vector` beim Start rechnen die heißen Schleifen über die **Java Vector API** (SIMD,
FMA; `decide_status` zeigt, womit gerechnet wird), sonst skalar. Rechenzeit (Laya, Apple-Silicon-Notebook):

| Entscheidung | Tokens | skalar | Vector API |
|---|---|---|---|
| 1 Frage, kurzer Text | 29 | 89 ms | 41 ms |
| 3 Fragen zu einem Satz | 141 | 518 ms | 151 ms |
| Ticket mit 4 Feldern (6 Fragen, davon 3 aus `multi`) | – | ~1,4 s | 378 ms |
| 1 Frage, maximale Eingabe | 1024 | 3,3 s | 1,2 s |

Jede Frage ist eine eigene Sequenz aus Frage, Optionen und Eingabe (max. 1024 Tokens) – die Rechenzeit wächst mit
Fragen × Länge der Eingabe; jede Option eines `multi`-Feldes ist eine Frage.

### Git-Server und Pull Requests (ServiceLoader)

Das Modul **Pull Requests** folgt demselben Muster über `modules/pr/spi`: `GitServerProvider` (ID, Felder, Hilfetexte)
erzeugt einen `GitServer` mit `list`, `get`, `diff`, `threads`, `projectOfRemote` und optional `ownsKey`; Schreiben
(`create`, `update`, `markReady`, `comment`, `reply`, `resolve`, `review`, `merge`, `decline`) sind `default`-Methoden, ebenso die Branch-Operationen `defaultBranch`, `branchHead` und
`deleteBranch`. Einstellungen und `HttpJson` teilt
es mit den Ticket-Providern. Mitgeliefert sind

| Provider | Anbindung | Repository | Pull Request | Threads auflösen |
|---|---|---|---|---|
| `github` | REST + GraphQL (Review-Threads) | `owner/repo` | `owner/repo#12`, URL | Code-Threads (`PRRT_…`) |
| `gitlab` | REST v4 (Merge Requests, Diskussionen, Pipeline inkl. fehlgeschlagener Jobs) | `gruppe/projekt` | `gruppe/projekt!12`, URL | Diskussionen |
| `bitbucket` | Cloud: API 2.0 (API-Token mit E-Mail als Basic oder Access Token als Bearer); Data Center: REST 1.0 + Build-Status (HTTP Access Token) – `deployment=auto` erkennt Cloud an bitbucket.org | `workspace/repo` bzw. `PROJ/repo`, `~user/repo` | `…#12`, URL | Code-Kommentare (Cloud), Threads und Aufgaben (DC) |

Server und Repository ergeben sich aus dem Remote (`remote`, Standard `origin`) des lokalen Repositories – die
Repository-Liste übernimmt das Modul beim ersten Start aus dem Modul Git, am Team-Server kommt sie aus den Projekten.
Ohne `pr` beziehen sich `pr_get`, `pr_diff`, `pr_comments`, `pr_reply` … auf den offenen Pull Request des aktuellen
Branches. `pr_create` nimmt den aktuellen Branch als Quelle und den Standard-Branch als Ziel und lehnt ab, solange der
Branch nicht gepusht ist; `pr_create_draft` legt ihn ebenso als Entwurf an, `pr_mark_ready` gibt den Entwurf später
zum Review frei (GitHub per GraphQL, GitLab durch Entfernen des „Draft:“-Präfixes im Titel bzw. Quick Action `/ready`,
Bitbucket mit `draft: false`, Data Center ab 8.18). `pr_push` ruft `git push --porcelain -u <remote> <branch>` mit den Zugangsdaten des Rechners
auf (SSH-Schlüssel, Credential Manager), nicht interaktiv (`GIT_TERMINAL_PROMPT=0`), nie Force und nie auf
`main`/`master` bzw. den Standard-Branch des Remotes.

`pr_decline` lehnt einen offenen Pull Request ab (Bitbucket: Decline, GitHub/GitLab: Close); die Begründung wird vorher als
Kommentar angelegt, `deleteSourceBranch=true` löscht danach den Quell-Branch, sofern er im selben Repository liegt
(`PullRequest.fromFork`) und kein anderer Pull Request aus ihm offen ist. `pr_delete_branch` löscht einen Branch auf dem
Server – nie den Standard-Branch, nie bei offenem Pull Request; die Antwort nennt den letzten Commit zum Wiederherstellen.
Den lokalen Branch lassen beide stehen. Ablauf und Prüfungen stehen provider-unabhängig im Modul; ein Provider liefert nur
die Einzelschritte `decline`, `defaultBranch`, `branchHead` und `deleteBranch` (Bitbucket Data Center: branch-utils,
Cloud: refs/branches, GitHub: git/refs, GitLab: repository/branches).

`pr_comment` kommentiert mit `path` und `line` eine Zeile der neuen Fassung, mit `path` ohne `line` die Datei als Ganzes
(GitHub `subject_type=file`, GitLab ab 16.4 `position_type=file`, Bitbucket Anker ohne Zeile); `pr_comments` zeigt
solche Threads als „Datei“. Kommentare von Integrationen – GitHub Apps und Bots, GitLab-Projekt-/Gruppen-Bots und
Dienstkonten, Bitbucket-App-Konten (Cloud) bzw. Dienstkonten (DC) – tragen „[Integration]“. `pr_insights` liest die
Berichte von Integrationen zum letzten Commit – in Bitbucket „Qualitätsberichte“/„Integrationen“ am Pull Request:
Bitbucket Code Insights (Berichte mit Schlüssel, Kennzahlen und Annotations), GitHub Check-Runs mit Ausgabe und
Annotations, GitLab Testbericht der Pipeline, Code Quality (Premium, über GraphQL) und externe Status-Checks
(Ultimate). Befunde stehen nach Schwere sortiert; `pr_get` fasst die Berichte in einer Zeile zusammen
(„4 Bericht(e), 1 fehlgeschlagen: API-Scanner (6 Befund(e): 1 HIGH, 5 LOW)“).

Typischer Ablauf „Review-Kommentare abarbeiten“: `pr_comments unresolved=true` → Code ändern, `git_commit` → `pr_push`
→ je Thread `pr_reply` (was geändert wurde) → `pr_resolve`. Ein Review schließen `pr_approve` (Freigabe, Kommentar
optional) und `pr_changes_required` (Änderungen anfordern mit Begründung) ab – Schalter `allowReview`; GitLab hat für
„Änderungen angefordert“ keinen REST-Endpunkt, der Status kommt über die Quick Action `/submit_review requested_changes`
im Kommentar (ältere GitLab-Versionen: nur Kommentar), Bitbucket Data Center setzt „Needs work“. `writeProjects` schränkt alle schreibenden Tools auf
Repositories ein (`github:octo/*`, `PROJ/app`); geprüft wird das Repository aus dem Pull-Request-Schlüssel.
Kommentare, Antworten und Beschreibungen tragen die Kennzeichnung aus dem Modul **Kennzeichnung**
(`commentSuffix` = eigene für Pull Requests). Ein weiterer Server (z.B. Gitea) braucht eine
`GitServerProvider`-Klasse und eine Zeile in
`src/main/resources/META-INF/services/systems.grebe.devtools.mcp.modules.pr.spi.GitServerProvider`.

### CI/CD (ServiceLoader)

Das Modul **CI/CD** folgt demselben Muster über `modules/ci/spi`: `CiProvider` (ID, Felder, Hilfetexte) erzeugt ein
`CiSystem` mit `builds`, `get`, `log`, `projectOf` und optional `projectOfRemote`, `ownsKey` und `workflows`;
Steuern (`start`, `cancel`, `retry`) sind `default`-Methoden. Der Status ist über alle Systeme vereinheitlicht
(`queued`, `running`, `success`, `failed`, `unstable`, `canceled`, `skipped`, `manual`), daneben steht der Wortlaut
des Systems. Einstellungen und `HttpJson` teilt es mit den Ticket- und Git-Server-Providern. Mitgeliefert sind

| Provider | Anbindung | Projekt | Build | Jobs | Wiederholen |
|---|---|---|---|---|---|
| `github` | REST (Actions) | `owner/repo` | `owner/repo#<Lauf-ID>`, Lauf-/Job-URL | Jobs mit fehlgeschlagenen Schritten, Log je Job | fehlgeschlagene Jobs oder ganzer Lauf |
| `gitlab` | REST v4 (Pipelines, Jobs) | `gruppe/projekt` | `gruppe/projekt#<Pipeline-ID>`, Pipeline-/Job-URL | Jobs nach Stage, Log je Job | fehlgeschlagene Jobs oder neue Pipeline auf dem Branch |
| `jenkins` | Remote-API (`api/json`), Stages über Pipeline Stage View (`wfapi`) | Job-Pfad über Ordner `team/app`, Multibranch `team/app/main` | `team/app#42`, `lastBuild`, Build-URL | Stages; Log je Build (`consoleText`) | Neustart mit denselben Parametern |

System und Projekt ergeben sich aus dem Remote (`remote`, Standard `origin`) des lokalen Repositories – wie bei Pull
Requests. Jenkins kennt keine Repositories; dafür ordnet *Job-Zuordnung* Repository-Pfade aus dem Remote Jobs zu
(`octo/app = team/app`). Ohne `build` beziehen sich `ci_get` und `ci_log` auf den neuesten Build des aktuellen Branches;
`ci_list branch=current` filtert auf ihn. In Multibranch-Projekten wählt `branch` den Branch-Job, bei anderen
Jenkins-Jobs setzt er einen Parameter `BRANCH`, `BRANCH_NAME`, `GIT_BRANCH` oder `REF`. GitHub startet Workflows per
`workflow_dispatch` (Parameter `workflow`: Dateiname, ID oder Name aus `ci_workflows`); die Job-Logs holt der Provider
über die Weiterleitung der API, ohne das Token an den Speicherdienst zu schicken. Jenkins meldet sich mit Benutzer und
API-Token an (Basic), damit braucht es kein CSRF-Crumb.

Typischer Ablauf „roten Build untersuchen“: `ci_get` → `ci_log` (erster fehlgeschlagener Job, `grep=error`) → Ursache
im Code beheben, committen, pushen → `ci_list branch=current`. `writeProjects` schränkt Starten, Abbrechen und
Wiederholen auf Projekte ein (`github:octo/*`, `jenkins:team/*`); geprüft wird das Projekt aus dem Build-Schlüssel. Ein
weiteres System (z.B. Azure Pipelines, Bamboo) braucht eine `CiProvider`-Klasse und eine Zeile in
`src/main/resources/META-INF/services/systems.grebe.devtools.mcp.modules.ci.spi.CiProvider` – auch aus einem Plugin.

### SSH

Verbindungen werden unter Module → SSH als Tabelle gepflegt (Name, Host, Port, Benutzer, Passwort, optional
Schlüsseldatei + Passphrase und eine Beschreibung für das LLM). Die ganze Liste liegt verschlüsselt in `settings.json`;
das LLM sieht nur Name, `benutzer@host:port`, Anmeldeverfahren und Beschreibung. Alle Tools nehmen `connection`
(Name, ohne Groß-/Kleinschreibung; leer = die einzige Verbindung).

* `ssh_exec` führt eine Befehlszeile in der Login-Shell aus (kein PTY), optional mit `workDir` und `stdin`; Ausgabe
  getrennt nach stdout/stderr, begrenzt auf „Max. Ausgabe (KB)“ und „Max. Ausgabezeilen“, Abbruch nach
  „Max. Befehlsdauer“. Sitzungen werden je Verbindung wiederverwendet (nach 10 min Leerlauf, bei geänderter
  Konfiguration und beim Beenden geschlossen). `ssh_disconnect` trennt sie sofort; offene Shells bleiben davon unberührt.
* Interaktive Shells für Abläufe über mehrere Befehle: `ssh_shell_open` → `ssh_shell_exec` → … → `ssh_shell_close`.
  Zustand (Verzeichnis, Variablen) bleibt erhalten. Ein Hintergrund-Thread puffert die Ausgabe; `ssh_shell_exec` wartet
  auf Exit-Code und Arbeitsverzeichnis oder liefert nach dem Timeout die Teilausgabe – der Befehl läuft weiter.
  `ssh_shell_read` holt die neue Ausgabe seit dem letzten Lesen (Mitlesen lang laufender Befehle) und meldet das Ende,
  `ssh_shell_send` schickt Eingaben (Rückfragen, REPL) oder `ctrl=c`. Optional mit PTY (sudo, top, less); Steuersequenzen
  werden entfernt. Befehlsgrenzen erkennt das Modul an Markierungen (POSIX-Shell):
  `{ printf '%s%s\n' 'DTMCP_B_' '<nonce>'; befehl⏎}; printf '%s%s__%s__%s\n' 'DTMCP_E_' '<nonce>' "$?" "$PWD"`. Der Block
  wird ganz gelesen, bevor der Befehl startet (ein Programm, das von stdin liest, verschluckt die Endmarkierung nicht);
  die Markierungen werden aus getrennten Teilen zusammengesetzt, damit das Echo mit PTY nie eine fertige enthält, und die
  Nonce ist zufällig (64 Bit), damit sich kein Exit-Code fälschen lässt – beides nach dem Vorbild von
  [ssh-mcp](https://github.com/tufantunc/ssh-mcp).
* Während `ssh_exec`, `ssh_shell_exec` und `ssh_shell_read` warten, sendet der Server die jeweils letzte Ausgabezeile als
  `notifications/progress`, sofern der Client ein `progressToken` mitschickt (`core/ToolProgress` aus der Plugin-API,
  für alle Module und Plugins nutzbar; die MCP-Anbindung macht `core/McpProgress`).
  Das sieht nur der Nutzer im Client – das LLM bekommt Ausgabe ausschließlich über die Tool-Ergebnisse. Jede Shell hat eine eigene SSH-Sitzung; höchstens „Max. offene Shells“, geschlossen nach
  „Shells schließen nach“ Minuten ohne Nutzung, bei geänderter Konfiguration und beim Beenden.
* Abbrechen ist ehrlich: bei Zeitüberschreitung von `ssh_exec` und bei `ssh_shell_close` (^C, `exit`) folgt die
  Signal-Leiter INT → TERM → KILL; das Ergebnis sagt, ob der Kanal danach zu ist oder der Prozess womöglich weiterläuft
  (Server ohne Signal-Unterstützung, Prozess ignoriert Signale).
* `ssh_sudo` (Schalter, Standard aus) führt `sudo -S -p '' -- sh -c '…'` aus; das Passwort (eigenes Feld je Verbindung,
  leer = Login-Passwort) geht per stdin an sudo, nie in die Befehlszeile oder zum LLM, und wird in der Ausgabe maskiert.
  Vorher prüft `sudo -n true`, ob überhaupt ein Passwort verlangt wird – sonst landete es auf dem stdin des Befehls.
* `ssh_upload`/`ssh_download` (Schalter, Standard aus) übertragen Dateien per SFTP zwischen diesem Rechner und dem
  Server, auch binär und groß, ohne den Inhalt durch den Kontext des LLM zu schicken. Lokal nur innerhalb von
  „Lokale Verzeichnisse für Übertragungen“ (auch Symlinks werden aufgelöst geprüft); vorhandene Ziele nur mit
  `overwrite=true`. Fortschritt in Prozent als `notifications/progress`.
* `ssh_list_dir`, `ssh_read_file` (Zeilenbereich, Binärdateien werden abgelehnt) und `ssh_write_file` laufen über SFTP.
* Host-Keys: `accept-new` (Standard) merkt sich den Schlüssel beim ersten Verbinden in `~/.devtools-mcp/ssh_known_hosts`
  und lehnt einen geänderten ab; `strict` akzeptiert nur Hosts, die schon in der Datei stehen. *Verbindung testen*
  verbindet sich mit jeder Verbindung und zeigt Server-Version und Fingerprint.

### Browser (Selenium)

Steuert einen echten Browser auf dem Rechner des Nutzers – ähnlich der Browser-Erweiterung eines KI-Clients, aber für
jeden Browser mit WebDriver und ohne Erweiterung. Der Browser läuft standardmäßig mit Fenster, damit der Nutzer zusieht;
*Ohne Fenster (headless)* bzw. `browser_open headless=true` startet ihn unsichtbar.

* **Browser:** `chrome`, `firefox`, `edge`, `safari`. Selenium Manager (in Selenium enthalten) lädt den passenden Treiber
  und – fehlt er – den Browser selbst (Chrome for Testing, Firefox) nach `~/.cache/selenium`. Safari bringt
  `safaridriver` mit; einmalig im Menü *Entwickler* „Entfernte Automation erlauben“. Unter *Weitere Browser* trägt man
  Browser auf Basis einer Engine mit eigenem Programm ein (Name, Engine `chrome`/`edge`/`firefox`, Programm, Argumente),
  z.B. Brave, Vivaldi, Opera, Chromium oder LibreWolf; `browser_open browser=brave`. Mit *Selenium Grid* (z.B. ein
  `selenium/standalone-chrome`-Container) startet `browser_open remote=true` dort.
* **Sitzungen:** jede Sitzung hat eine ID (`b1`, `b2` …), ohne Angabe gilt die zuletzt verwendete. Höchstens *Max. offene
  Browser*; geschlossen nach *Browser schließen nach* Minuten ohne Nutzung, bei geänderter Konfiguration und beim Beenden.
  `browser_navigate` mit `url` startet den Standard-Browser, wenn keiner offen ist. Mit *Profilverzeichnis* bleiben
  Anmeldungen zwischen Starts erhalten (sonst frisches, temporäres Profil).
* **Lesen:** `browser_read_page` listet bedienbare Elemente (Links, Buttons, Felder, Auswahllisten, ARIA-Rollen, auch in
  offenen Shadow-DOMs) als `[e12] button "Speichern" disabled`, `mode=all` zusätzlich Überschriften, Texte, Bilder und
  Zellen. Die Referenz steht als `data-mcp-ref` am Element und gilt bis zur nächsten Navigation; Klick- und
  Eingabe-Tools nehmen `ref`, einen `selector` (CSS, XPath `//…`, `text=…`) oder Koordinaten. Passwortfelder zeigen ihren
  Wert nie. `browser_text` liefert den Lesetext, `browser_find` sucht nach Text oder Selektor.
* **Screenshots** gehen als MCP-`ImageContent` an den Client (das LLM sieht das Bild): sichtbarer Ausschnitt, ein
  Element oder `fullPage` (Firefox nativ, Chrome/Edge per CDP), verkleinert auf *Max. Bildkante* (PNG, große Bilder JPEG).
  `x`/`y` von `browser_click`, `browser_hover`, `browser_scroll` und `browser_drag` beziehen sich auf die Pixel des
  letzten Ausschnitt-Screenshots und werden in CSS-Pixel umgerechnet. Optional zusätzlich im *Ablageordner*.
  Für eigene Module und Plugins: `core/ToolImages.add(bytes, mimeType)` aus der Plugin-API hängt ein Bild an das
  Ergebnis des laufenden Tool-Aufrufs; `McpRuntime` legt es neben den Text, an Kürzen und Protokoll vorbei.
* **Konsole und Netzwerk** schneidet WebDriver BiDi ab dem Start mit (Chrome, Edge, Firefox; je Sitzung die letzten
  1000 Einträge): `browser_console` (Stufen, JS-Fehler, Muster), `browser_network` (Methode, Status, Typ, Größe, URL,
  `onlyErrors`). Ohne BiDi (Safari, angehängte Browser) hängt sich das Modul nach jeder Aktion per Skript an
  `console.*` und an Fehler der Seite – erfasst wird dann erst ab der ersten Aktion auf einer Seite –, und
  `browser_network` liest die Resource Timing API der aktuellen Seite (ohne Methode und Abbrüche).
* **Safari:** einmalig „Entfernte Automation erlauben“ (Einstellungen → Entwickler) oder `safaridriver --enable`; kein
  headless. Safari verwirft Eingaben an ein Fenster ohne Fokus – vor Klicks, Tippen und Tasten holt das Modul das
  Fenster deshalb nach vorn – und beginnt eine durch Klick ausgelöste Navigation verzögert (das Modul wartet bis zu
  600 ms darauf). Die Integrationstests laufen mit `-Pbrowser=firefox|edge|safari` gegen einen anderen Browser als
  Chrome.
* **Aktionen sichtbar** (*Aktionen im Browser anzeigen*, Standard an, nicht headless): WebDriver bewegt nur einen
  virtuellen Zeiger im Browser, nicht den Mauszeiger des Systems. Damit der Nutzer sieht, was passiert, legt das Modul
  eine Ebene über die Seite – leuchtender Rahmen, solange gesteuert wird, ein Zeiger, der vor jedem Klick, Tippen,
  Zeigen, Scrollen und Ziehen zum Ziel gleitet (*Dauer der Zeigerbewegung*, 0 = sofort), eine Welle beim Klick und oben
  eine Leiste mit *Beschriftung*, aktueller Aktion und **Stopp**. Nach „Stopp“ lehnen alle Eingabe-Tools ab, bis der
  Nutzer „Fortsetzen“ drückt. Die Ebene (`#__mcp_overlay`, Shadow-DOM, `pointer-events: none`) fängt keine Klicks ab,
  fehlt in Screenshots und in browser_read_page/browser_find und wird nach Navigationen neu angelegt.
* **Dialoge:** `alert`/`confirm`/`prompt` bleiben offen, bis `browser_dialog` sie bestätigt oder abbricht; Aktionen,
  die einen Dialog öffnen, melden das im Ergebnis.
* **Freigaben:** *Erlaubte Hosts* (leer = alle; `*.firma.de` gilt auch für `firma.de`, mit Port nur dieser Port) und
  *Gesperrte Hosts* (Vorrang) gelten für `browser_open`/`navigate`/`tabs` und für Seitenwechsel durch Klicks oder
  Eingaben – führt eine Aktion auf eine nicht freigegebene Adresse, geht der Browser zurück und das Tool meldet einen
  Fehler. Nur `http(s)`, `about:` und `data:`; `file://` nur mit eigenem Schalter.
* **Schalter:** *Seiten bedienen* (Standard an) für Klicken, Tippen, Tasten, Auswahl, Maus, Scrollen, Ziehen;
  *JavaScript ausführen* (`browser_execute_js`), *An laufende Browser anhängen* (`browser_open attach=localhost:9222` für
  einen selbst mit `--remote-debugging-port` und eigenem `--user-data-dir` gestarteten Chrome/Edge – samt dessen
  Anmeldungen) und *Datei-Uploads* (`browser_upload`, nur aus *Verzeichnisse für Uploads*) sind standardmäßig aus.
* *Verbindung testen* startet den Standard-Browser ohne Fenster (und, falls eingetragen, im Grid) und zeigt die Version.

### IDE (ServiceLoader)

Öffnet Projekte in der IDE des Nutzers, schließt sie wieder und zeigt ihm Code-Stellen – etwa die Ursache eines Fehlers
oder die gerade geänderte Zeile. Die Tools wirken auf seinem Bildschirm und ändern keine Dateien; Projekte und Dateien
müssen in freigegebenen Projekten liegen (wie bei Git und Build, auch Verzeichnisse darin wie Module oder Worktrees).

Das Modul folgt dem Muster der anderen Provider über `modules/ide/spi`: `IdeProvider` (ID, Felder, `recognizes`)
erzeugt eine `Ide` mit `probe`, `openProject` und `show`; `closeProject` und `diff` sind `default`-Methoden, was eine
IDE kann, meldet `capabilities()`. Mitgeliefert sind

| Provider | Anbindung | Öffnen | Zeigen | Schließen | Vergleich |
|---|---|---|---|---|---|
| `intellij`, `pycharm`, `webstorm`, `rider`, `clion`, `goland`, `android-studio` | Starter (`idea` …, Toolbox-Skript; macOS `open -na <App>/Contents/MacOS/idea --args`) | `idea <ordner>` | `--line`, `--column` | – | `idea diff` |
| `vscode`, `vscodium`, `cursor` | Befehl `code`/`codium`/`cursor` | `code <ordner>` | `code <projekt> -g datei:zeile:spalte` (im Fenster des Projekts) | – | `code -d` |
| `eclipse` | Starter `--launcher.openFile` (macOS `open -a Eclipse.app`), optional Workspace (`-data`) | Ordner per Smart Import | `datei:zeile:spalte` (macOS ohne Zeile) | – | – |
| `netbeans` | Starter `--open` | Projektordner | `datei:zeile` | – | – |
| `visualstudio` (Windows) | Automatisierung (DTE aus der Running Object Table) per Windows PowerShell, sonst `devenv.exe` | Projektmappe (`*.sln`, `*.slnx`) bzw. Ordner; schon offen → Fenster aktiv | Instanz des Projekts, sonst `devenv /Edit` | nur ohne ungespeicherte Änderungen | `devenv /Diff` |
| `xcode` (macOS) | `xed`, AppleScript | `.xcworkspace` vor `.xcodeproj`, Swift-Paket | `xed --line` | Xcode fragt nach Ungespeichertem | FileMerge (`opendiff`) |

Das *Programm* jeder IDE sucht das Modul selbst (eingetragener Pfad, `PATH`, Toolbox-Skripte und übliche
Installationsorte, unter Windows `%LOCALAPPDATA%`/`Program Files`, für Visual Studio `vswhere`); beim ersten Start sind
die gefundenen IDEs eingeschaltet. Ohne Angabe von `ide` nimmt ein Aufruf die *Standard-IDE*, bei `auto` die erste aktive,
die Spuren im Projekt erkennt (`.idea`, `.vscode`, `.project`, `nbproject`, `*.sln`, `*.xcodeproj` …), sonst die erste
aktive. Der Starter gibt den Auftrag an die laufende IDE weiter und endet; läuft er nach der *Wartezeit* noch, ist er die
gerade gestartete IDE und bleibt offen.

Projekte schließen können JetBrains-IDEs, VS Code, Eclipse und NetBeans von außen nicht – `ide_close_project` sagt das
dann und das LLM bittet den Nutzer darum. Eine weitere IDE (z.B. Zed, Sublime Text, Fleet) braucht eine
`IdeProvider`-Klasse und eine Zeile in
`src/main/resources/META-INF/services/systems.grebe.devtools.mcp.modules.ide.spi.IdeProvider` – auch aus einem Plugin
(`api-version: 4`).

### IDE-Plugin: Editor und Cursor der KI

Die Starter oben können eine IDE nur von außen anstoßen. Was der Nutzer gerade offen und markiert hat und ein eigener
Cursor der KI brauchen das Plugin **DevTools MCP** in der IDE (`ide-plugins/intellij`, IntelliJ IDEA und die anderen
JetBrains-IDEs ab 2025.1):

- `ide_editor`: je geöffnetem Projekt aktive Datei, Cursor-Position, markierter Text und weitere offene Dateien –
  Projekte und Dateien außerhalb der Freigaben blendet die App aus. Das LLM ruft es auf, wenn der Nutzer sich auf „das
  hier“ oder „die Markierung“ bezieht.
- `ide_cursor` (Datei, Zeile, Spalte, optional Bereich bis `endLine`/`endColumn`, Beschriftung): ein beschrifteter
  Cursor der KI wie bei Code With Me – farbiger Strich, Namensschild hinter dem Zeilenende, Bereich hinterlegt, Marke
  in der Scrollleiste. Mit *Tools → Claude → Claude folgen* (Standard: an) öffnet die IDE die Datei ohne Fokuswechsel
  und scrollt hin; der Cursor des Nutzers bleibt, wo er ist. Bis zehn Minuten nach dem letzten Befehl springt der
  Cursor auch auf jede Änderung, die die KI von außen an einer geladenen Datei macht – so lässt sich live zusehen.
  Ohne `file` bzw. mit *Claude-Cursor ausblenden* verschwindet er.

Das Plugin lauscht nur auf `127.0.0.1` und verlangt ein Zugriffstoken (Anfragen mit `Origin`-Header, also aus dem
Browser, lehnt es ab). Port und Token legt es in `~/.devtools-mcp/ide/<pid>.json` ab (nur für den Nutzer lesbar); dort
findet die App jede laufende IDE. Zusätzlich ist es selbst ein MCP-Server (Streamable HTTP, `POST /mcp`, Tools `editor`
und `cursor`, ohne die Freigaben der App) – *Tools → Claude → MCP-Verbindung kopieren* legt den Befehl
`claude mcp add --transport http intellij http://127.0.0.1:<port>/mcp --header "Authorization: Bearer <token>"` in die
Zwischenablage; Port und Token bleiben über Neustarts gleich.

Bauen (eigener Gradle-Build, nicht Teil des Haupt-Builds), Ergebnis in `ide-plugins/intellij/build/distributions`,
installieren über *Settings → Plugins → ⚙ → Install Plugin from Disk*:

```bash
./gradlew -p ide-plugins/intellij buildPlugin
```

Ohne Download gegen eine installierte IDE: `-PlocalIde="/Applications/IntelliJ IDEA.app"`; `runIde` startet eine
Sandbox-IDE mit dem Plugin.

### Datenbanken (JDBC)

Verbindungen werden unter Module → Datenbanken (JDBC) als Tabelle gepflegt: Name, JDBC-URL, Benutzer, Passwort,
*Zugriff höchstens*, optional Treiber, Treiberklasse und eine Beschreibung für das LLM. Die Liste liegt verschlüsselt in
`settings.json`; das LLM sieht Name, URL (Passwort-Parameter und `benutzer:passwort@` darin maskiert – auch in
`permissions_overview`), Benutzer und Beschreibung. Alle Tools nehmen `connection` (Name, ohne Groß-/Kleinschreibung;
leer = die einzige Verbindung).

**Berechtigungen.** Jede Art von Anweisung hat einen eigenen Schalter und ein eigenes Tool – damit kennt das Modul
*Berechtigungen* sie (`permissions_overview module=jdbc` zeigt, welcher Schalter welches Tool freischaltet), und das LLM
kann eine fehlende mit `permissions_request tool=jdbc_delete` beim Nutzer anfragen:

| Schalter | Tool | Standard |
|---|---|---|
| — | `jdbc_connections`, `jdbc_databases`, `jdbc_tables`, `jdbc_describe`, `jdbc_disconnect` | an (mit dem Modul) |
| *Datensätze lesen* (`allowQuery`) | `jdbc_query` – SELECT, WITH, VALUES, SHOW, EXPLAIN | an |
| *Datensätze einfügen* (`allowInsert`) | `jdbc_insert` – Zeilen als JSON-Objekte oder INSERT-Anweisung | aus |
| *Datensätze ändern* (`allowUpdate`) | `jdbc_update` – UPDATE, MERGE, REPLACE | aus |
| *Datensätze löschen* (`allowDelete`) | `jdbc_delete` – DELETE | aus |
| *Struktur ändern* (`allowDdl`) | `jdbc_ddl` – CREATE, ALTER, DROP, TRUNCATE, RENAME, COMMENT | aus |
| *Beliebiges SQL ausführen* (`allowExecute`) | `jdbc_execute` – Prozeduren, PL/SQL- und T-SQL-Blöcke, GRANT, SET … | aus |

Zusätzlich deckelt *Zugriff höchstens* jede Verbindung: `read` (nur lesen – die Verbindung wird außerdem
schreibgeschützt geöffnet, z.B. für Produktion), `write` (lesen und Datensätze ändern) oder `all` (was die Schalter
erlauben). Den Deckel kann das LLM nicht anfragen.

**Einordnung der Anweisungen.** Jedes Tool führt genau eine Anweisung aus und nur die Arten, für die es freigegeben ist
(`SqlStatements`): ein Tokenizer überspringt Zeichenketten, Kommentare und quotierte Bezeichner und ordnet nach dem
ersten Schlüsselwort ein. Eingebettete Änderungen brauchen ihre eigene Berechtigung – ein Upsert
(`INSERT … ON CONFLICT DO UPDATE`) auch *ändern*, ein datenverändernder CTE (`WITH d AS (DELETE …) SELECT …`) auch
*löschen*, `SELECT … INTO` gilt als freies SQL. Weil Datenbanken Text unterschiedlich lesen (`\'` in MySQL, `#`- und
`/*! */`-Kommentare, `//` in H2, `$tag$` in PostgreSQL, `q'[…]'` in Oracle), wird jede Anweisung in drei Lesarten
untersucht und die mit den meisten Rechten genommen – eine zweite Anweisung lässt sich so nicht in einer Zeichenkette
verstecken. Die Kehrseite: ein `;` in PostgreSQL-`$tag$`- oder `E'…'`-Zeichenketten zählt als Trenner (dafür `$$`
oder `jdbc_execute` verwenden).

* `jdbc_query` läuft in einer schreibgeschützten Transaktion (`Connection.setReadOnly`, bei PostgreSQL
  `BEGIN READ ONLY`), die immer zurückgerollt wird. Funktionen mit Nebenwirkungen kann das nicht bei jeder Datenbank
  verhindern – für strikten Schutz einen Datenbankbenutzer mit Leserechten hinterlegen. Ergebnisse als Tabelle, CSV
  oder JSON, begrenzt auf *Max. Zeilen je Ergebnis* und *Max. Zeichen je Wert*.
* Werte gehen als Platzhalter `?` mit `params` an die Datenbank, gebunden mit dem Typ des Platzhalters bzw. der Spalte
  (`ParameterMetaData`, Spalten-Metadaten): `"2024-05-01"` wird ein DATE, `"42"` ein INTEGER – auch bei streng
  typisierten Datenbanken wie PostgreSQL.
* `jdbc_insert` nimmt Zeilen als `[{"spalte": wert}]` (bis 1000 je Aufruf); Tabellen- und Spaltennamen werden über die
  Metadaten aufgelöst (Groß-/Kleinschreibung egal) und quotiert, erzeugte Schlüssel kommen zurück.
* `jdbc_insert`/`jdbc_update`/`jdbc_delete` laufen in einer Transaktion: ein Fehler ändert nichts, `dryRun=true` führt
  aus, meldet die Zeilenzahl und rollt zurück. UPDATE und DELETE ohne WHERE nur mit `allRows=true`.
* `jdbc_ddl` und `jdbc_execute` laufen im Autocommit (manches geht nicht in einer Transaktion, etwa `VACUUM` oder
  `CREATE INDEX CONCURRENTLY`); `jdbc_execute` gibt den Text unverändert an den Treiber und liefert alle
  Ergebnismengen und Update-Zählungen.
* Fehler kommen mit Meldung, SQLState und Hinweis (Anmeldung, Netzwerk, fehlende Rechte, Zeitlimit) zurück; Passwörter
  werden aus jeder Meldung entfernt.

**Treiber.** Ohne Angabe nimmt das Modul einen Treiber aus dem Klassenpfad, der die URL annimmt (H2 ist eingebaut),
sonst den bekannten Treiber zum Subprotokoll der URL – PostgreSQL, MySQL, MariaDB, SQL Server (auch jTDS), Oracle, DB2,
AS/400, Informix, SAP HANA, SQLite, HSQLDB, Firebird, DuckDB, ClickHouse, Redshift, Snowflake, Trino, Exasol – in der
neuesten stabilen Version aus den Maven-Repositories des Plugin-Stores (Maven Central oder ein eigener Mirror, mit
Prüfsummen, Download nur beim ersten Zugriff). Im Feld *Treiber* lassen sich stattdessen Maven-Koordinaten
`groupId:artifactId[:version]` angeben (z.B. eine ältere Version für einen alten Server; mit Version auch ohne
Netzwerk aus dem Cache) oder Pfade zu JAR-Dateien bzw. Verzeichnissen, getrennt durch `;`. Jeder Treiber bekommt einen
eigenen Class-Loader, sodass verschiedene Versionen nebeneinander laufen. Verbindungen werden je Datenbank
wiederverwendet (höchstens zwei freie, geschlossen nach 10 Minuten Leerlauf, bei geänderter Konfiguration oder mit
`jdbc_disconnect`). *Verbindung testen* verbindet sich mit jeder Verbindung und zeigt Produkt, Version, Treiber und was
erlaubt ist.

### Datenbank-Branches (Dolt)

[Dolt](https://github.com/dolthub/dolt), [Doltgres](https://www.doltgres.com/) und
[Doltlite](https://github.com/dolthub/doltlite) versionieren Daten wie Git. Unter Module → Datenbank-Branches (Dolt)
wird je Datenbank eingetragen: Name, *Art* (`dolt`, `doltgres`, `doltlite`), das *Git-Arbeitsverzeichnis* (Repository
oder Worktree), dessen Branch sie folgt, der *Ort* (`host[:port]/datenbank` bzw. der Pfad der Doltlite-Datei),
Benutzer, Passwort (verschlüsselt, nie an das LLM) und optional ein fester *Startpunkt neuer Branches*.

**Wechselt der Git-Branch, wechselt die Datenbank mit** – egal ob über `git_checkout`, die IDE oder die Shell: Gibt es
in der Datenbank noch keinen gleichnamigen Branch, wird er angelegt – vom Branch, auf dem die Datenbank gerade steht
(wie `git checkout -b`), oder vom eingetragenen Startpunkt. Danach landen neue Verbindungen ohne Branch-Angabe auf ihm:

| Art | Branch anlegen | Ausgecheckt für neue Verbindungen |
|---|---|---|
| Dolt (MySQL-Protokoll) | `CALL DOLT_BRANCH(name, start)` | `SET PERSIST <db>_default_branch` – sofort und über Neustarts |
| Doltgres (PostgreSQL-Protokoll) | `SELECT dolt_branch(name, start)` | geht in Doltgres 1.4 noch nicht (der Server nimmt `<db>_default_branch` im `SET` nicht an) – die Anwendung verbindet sich über `…/db/branch`; die Meldung nennt die URL |
| Doltlite (Datei) | `dolt_branch(name, start)` | `dolt_default_branch(name)` – steht in der Datei |

* Den Wechsel meldet ein `WatchService` auf dem Git-Verzeichnis (dort liegt `HEAD`, bei Worktrees das Ziel der Datei
  `.git`) binnen Millisekunden; im Test lagen Checkout bis umgestellter Branch unter 0,2 s, Anlegen und Umstellen
  dauerten bei Dolt 65 ms, bei Doltlite 120 ms. Zusätzlich wird alle 10 s nachgesehen und ein gescheiterter Abgleich
  (Server lief nicht) nach 15 s wiederholt. Losgelöster HEAD (Rebase, Bisect, Tag) ändert nichts.
* Nach jedem `git_*`-Tool wird sofort abgeglichen; was sich an den Datenbanken geändert hat (oder fehlschlug), steht
  einmal im Ergebnis des Tools. `dolt_status` zeigt Git-Branch, Standard-Branch, Branches und letzten Abgleich jeder
  Datenbank, `dolt_sync` gleicht sofort ab. Im Modul gibt es dafür *Jetzt abgleichen*.
* Ein fehlender Branch wird immer zuerst angelegt: zeigt `<db>_default_branch` bei Dolt auf einen Branch, den es nicht
  gibt, lehnt der Server jede neue Verbindung auf die Datenbank ab.
* Offene Verbindungen bleiben auf ihrem Branch – eine laufende Anwendung sieht den neuen erst nach dem Neuverbinden.
  Freie Verbindungen der jdbc_*-Tools auf dieselbe Dolt-Datenbank (ohne Branch in der URL) werden geschlossen, damit
  `jdbc_query` gleich den neuen Branch liest.
* Treiber für Dolt (MySQL Connector/J) und Doltgres (pgJDBC) lädt das JDBC-Modul beim ersten Zugriff per Maven.
  Doltlite hat keine Java-Bindings; das Modul ruft das Programm `doltlite` auf (Pfad im Modul oder im `PATH`, Download
  unter [Releases](https://github.com/dolthub/doltlite/releases)) und gibt das SQL über die Standardeingabe.
* Commits, Diffs und Merges der Daten: bei Dolt/Doltgres über `jdbc_execute` (`CALL DOLT_COMMIT('-Am', '…')`,
  `SELECT * FROM dolt_diff(…)`) mit einer Verbindung im JDBC-Modul.

Tests: `DoltServerContainerTest` startet `dolthub/dolt-sql-server` und `dolthub/doltgresql` mit podman oder docker
(übersprungen ohne Image), `DoltliteBackendTest` braucht `doltlite` im `PATH` oder `-Pdoltlite=<pfad>`.

### SQL-Protokoll (p6spy)

Liest das Protokoll, das eine Anwendung mit dem JDBC-Proxy [p6spy](https://github.com/p6spy/p6spy) schreibt – welche
Statements eine Aktion ausgelöst hat, welche teuer sind und wo dasselbe Statement in einer Schleife läuft (N+1). Die
Anwendung bindet p6spy selbst ein (Treiber `com.p6spy.engine.spy.P6SpyDriver` mit URL `jdbc:p6spy:…` oder Spring Boot
`com.github.gavlyukovskiy:p6spy-spring-boot-starter`) und schreibt per `appender=com.p6spy.engine.spy.appender.FileLogger`
in `logfile` (Standard `spy.log`). Erkannt werden `SingleLineFormat` (mit und ohne `url`) und das Standardmuster von
`CustomLineFormat`; andere Zeilen (Stacktraces) werden übergangen, `MultiLineFormat` nicht unterstützt.

* Dateien nur aus *Verzeichnisse mit p6spy-Protokollen* und den globalen *Freigaben*.
* Jedes Ergebnis endet mit `since=<Byte-Position>`; mit diesem Wert liefert der nächste Aufruf nur das seither
  Protokollierte – vor einer Aktion merken, danach auswerten. Ist die Datei kürzer (neu angelegt), wird von vorn gelesen.
* Große Protokolle werden nur vom Ende her gelesen (*Max. gelesene MB*, Standard 32).
* Proxy, Leser und Auswertung stammen aus `sqlproxy-core` (Submodule [sqlproxy](https://github.com/OriginalFelix/sqlproxy));
  dieselben Protokolle zeigt auch dessen eigenständige Oberfläche (`./gradlew -p sqlproxy :sqlproxy-app:run`).
* `p6spy_analyze` fasst Statements nach SQL ohne Werte zusammen (Strings, Zahlen, `IN (…)`-Listen → `?`) und meldet
  N+1-Verdacht, wenn dasselbe Statement mindestens `repeats`-mal (Standard 5) direkt hintereinander auf einer Connection
  läuft.

**SQL-Proxy ohne p6spy in der Anwendung:** `p6spy_proxy_start(target=host:port, logFile)` startet einen TCP-Proxy auf
`localhost` vor einer beliebigen Datenbank; die Anwendung verbindet sich statt zur Datenbank zu `localhost:<port>`. Der
Proxy reicht alle Bytes unverändert weiter und schreibt SQL-Text, den er in den Anfragen erkennt (UTF-8/Latin-1 oder
UTF-16LE wie bei SQL Server), im `SingleLineFormat` nach `logFile` (ein Verzeichnis bekommt
`spy-proxy-<host>-<port>.log`, nur in den freigegebenen Verzeichnissen) – auswerten mit denselben Tools. Das
Wire-Protokoll wird nicht ausgewertet, daher:

* nur ohne TLS (PostgreSQL `sslmode=disable`, MySQL `useSSL=false`/`sslMode=DISABLED`, SQL Server `encrypt=false`,
  Oracle ohne Native Network Encryption);
* Prepared Statements erscheinen mit Platzhaltern (`?`, `$1`, `:1`), ohne Werte;
* Dauer = Zeit bis zum ersten Antwort-Byte der Datenbank; jede TCP-Verbindung ist eine Connection;
* bei Oracle können in langen Statements einzelne Längenbytes (`@`) stehen.

Proxys laufen bis `p6spy_proxy_stop` (ohne `port` alle) oder bis die App beendet bzw. das Profil gewechselt wird.

### HTTP-Proxy (Mitschnitt & Mocks)

Lokaler Forward-Proxy wie Fiddler/FiddlerCore, für Prozesse in jeder Sprache: `http_proxy_start` startet ihn auf
`127.0.0.1` und nennt, womit ein Prozess darüber läuft – `HTTP_PROXY`/`HTTPS_PROXY` plus CA-Datei (`SSL_CERT_FILE`,
`REQUESTS_CA_BUNDLE`, `CURL_CA_BUNDLE`, `NODE_EXTRA_CA_CERTS`) bzw. für Java `-Dhttp(s).proxyHost/-Port` und
`-Djavax.net.ssl.trustStore` (auch über `JAVA_TOOL_OPTIONS`). Je Prozess ein eigener Proxy hält die Mitschnitte getrennt.

* HTTPS wird per CONNECT angenommen und mit einer eigenen Root-CA entschlüsselt; sie entsteht einmal unter
  `~/.devtools-mcp/http-proxy` (`ca.p12` nur für den Benutzer lesbar, dazu `ca.pem`, `ca-bundle.pem` und
  `truststore.p12` = CA plus die CAs der JDK). Vertraut ein Prozess der CA nicht, erscheint im Mitschnitt
  „TLS-Handshake fehlgeschlagen“.
* Weitergereicht wird mit dem HTTP-Client der JDK (Zertifikate der Server werden normal geprüft, Redirects nicht
  verfolgt); Fehler beim Weiterreichen beantwortet der Proxy mit 502 und zeichnet sie auf.
* Mocks (`http_mock_add`): regulärer Ausdruck auf die volle URL, optional Methode, Status, Header, Body, Verzögerung und
  Anzahl; passende Anfragen erreichen den Server nicht – auch für Hosts, die es (noch) nicht gibt.
* `hosts` (z.B. `api.example.com, *.intern`) beschränkt Entschlüsseln, Aufzeichnen und Mocks auf diese Hosts; alle
  anderen reicht der Proxy unbesehen durch (HTTPS als reiner TCP-Tunnel).
* Aufgezeichnet werden die letzten 2000 Anfragen je Proxy, je Body bis 1 MB; `http_exchange` entpackt gzip/deflate.

**Systemweit wie Fiddler:** `http_proxy_start(system=true, hosts=…)` trägt den Proxy als System-Proxy für HTTP und
HTTPS ein – unter macOS per `networksetup` für jeden aktiven Netzwerkdienst (verlangt macOS dafür Administratorrechte,
fragt `osascript` einmal nach dem Passwort), unter Windows in den WinINET-Einstellungen des Benutzers (`HKCU`, ohne
Administratorrechte). `hosts` ist dann Pflicht, damit nicht aller private Verkehr im Mitschnitt landet (`*` = bewusst
alles). Die vorherigen Einstellungen sichert die App vor dem Ändern in `~/.devtools-mcp/http-proxy/system-proxy.properties`
und stellt sie bei `http_proxy_stop`, beim Beenden und – nach einem Absturz – beim nächsten Start wieder her. Damit
Programme HTTPS annehmen, einmal `http_ca_trust` (macOS: Anmelde-Schlüsselbund, Windows: Zertifikatspeicher des
Benutzers; mit `remove=true` wieder austragen). Den System-Proxy nutzen Browser (Firefox nur mit „Proxy-Einstellungen des
Systems“ und eigener CA-Verwaltung), Electron-, .NET- und macOS-Apps; Java nur mit `-Djava.net.useSystemProxies=true`,
curl, Python, Node und Go gar nicht (dafür die Umgebungsvariablen). Ist eine automatische Proxy-Konfiguration (PAC)
aktiv, weist `http_proxy_start` darauf hin. Linux: nicht unterstützt. Ein vorheriger Firmen-Proxy wird nicht
verkettet – der Proxy geht direkt ins Netz.
* Grenzen: Bodies werden am Stück gepuffert (bis 64 MB) – kein Streaming, also kein SSE und keine WebSockets; HTTP/1.1
  zum Client; der Proxy lauscht nur auf localhost.

### Chat-Systeme (ServiceLoader)

Das LLM schreibt dem Nutzer über einen Chat und bekommt von dort Antworten und Anweisungen – etwa Rückfragen und
Freigaben, während der Nutzer nicht am Rechner sitzt, oder „fertig“-Meldungen nach langen Aufgaben. Das Modul **Chat**
folgt dem Muster der Tickets über `modules/chat/spi`: `ChatProvider` (ID, Felder, Hilfetexte) erzeugt ein `ChatSystem`
mit `account`, `conversations`, `resolve`, `send`, `poll`, `history` und optional `react`, `markRead`, `login`.
Eingang, Warten auf Antworten, Markdown und Ausgabe übernimmt das Modul. Mitgeliefert sind

| Provider | Anbindung | Unterhaltung | Anmeldung | Warten auf Antworten |
|---|---|---|---|---|
| `matrix` | Client-Server-API `/_matrix/client/v3`, `/sync` mit Long-Polling | Raum: `!id:server`, `#alias:server` oder Name | Zugangstoken oder Benutzer + Passwort (Gerät „DevTools MCP“ mit fester ID; läuft ein Token ab, meldet sich das Modul mit dem Passwort neu an) | ja |
| `teams` | Microsoft Graph v1.0, delegiert – schreibt unter dem Konto des Nutzers | Chat (1:1, Gruppe, Besprechung): `19:…`, Thema oder Name/E-Mail des Gegenübers | im Browser per Device Code (App-Aktion „Anmelden“ oder `chat_login`), Refresh-Token verschlüsselt in `chat-state.json` | nur mit „Warten durch Abfragen“ (Standard aus, siehe unten) |

* `chat_send` schickt Markdown; Formatierung geht als HTML mit (commonmark mit GFM-Tabellen und Durchstreichen; Matrix
  `formatted_body`, Teams Nachrichtentext), rohes HTML im Text wird maskiert. `replyTo` antwortet auf eine Nachricht
  (Teams: `replyWithQuote`), `thread=true` im Matrix-Thread dieser Nachricht. „Kennzeichnung eigener Nachrichten“ stellt
  z.B. „🤖“ voran.
* `chat_ask` stellt eine Frage und wartet bis `waitSeconds` (Standard „Wartezeit auf Antworten“, höchstens
  „Max. Wartezeit“) auf die Antwort: bevorzugt eine Antwort bzw. Thread-Nachricht auf die Frage, sonst die erste
  Nachricht eines freigegebenen Absenders danach – samt direkt folgender Nachrichten desselben Absenders. Was vor der
  Frage einging, zählt nicht als Antwort und bleibt für `chat_receive` liegen. Während des Wartens meldet das Tool den
  Stand als `notifications/progress`.
* `chat_receive` liefert jede neue Nachricht genau einmal – aus allen aktiven Systemen (mit Präfix `[matrix]`/`[teams]`)
  oder einem – und wartet mit `waitSeconds`, bis etwas eingeht. Für „hör auf den Chat“ ruft das LLM es in einer Schleife
  auf. Abgeholte Nachrichten werden als gelesen markiert (abschaltbar), `chat_react` setzt z.B. 👀/✅.
* `chat_history` zeigt den Verlauf (auch eigene Nachrichten) und ändert nichts am Eingang; `chat_conversations` nennt je
  System Konto, Standard-Unterhaltung, freigegebene Absender, Unterhaltungen und offene Einladungen.
* Ohne `provider` wählt das Modul das System an der Unterhaltung bzw. Nachricht (`!…`/`$…` = Matrix, `19:…`/Zahlen =
  Teams), sonst das Standard-System bzw. das einzige aktive.

Empfangen ohne Hintergrund-Thread: Jeder Abruf setzt beim gespeicherten Stand des Kontos auf (Matrix `next_batch`,
Teams je Chat der Zeitpunkt der letzten Nachricht), der in `~/.devtools-mcp/chat-state.json` einen Neustart übersteht.
Beim allerersten Abruf gilt als neu, was der Nutzer noch nicht gelesen hat (Matrix `unread_notifications`, Teams
`viewpoint.lastMessageReadDateTime`). Mitgeholte, aber nicht abgefragte Nachrichten bleiben im Speicher, bis
`chat_receive` sie abholt; mehrere Clients am selben Profil teilen sich diesen Eingang. Eigene Nachrichten erkennt das
Modul an den gespeicherten IDs der zuletzt gesendeten (Matrix zusätzlich an der Transaktions-ID) – was unter demselben
Konto **ohne** das Modul geschrieben wurde, gilt als Nachricht des Nutzers. So funktioniert Teams, wo das Modul unter dem
Konto des Nutzers schreibt, und Matrix auch ohne eigenes Bot-Konto.

Von sich aus in eine laufende Sitzung schreiben (Push) kann der MCP-Server selbst nicht: Die *Channels* von Claude Code
(`notifications/claude/channel`) gibt es nur für per stdio gestartete MCP-Server, DevTools MCP spricht Streamable HTTP.
Dafür gibt es den [stdio-Proxy](#claude-code-über-stdio-tools-und-channel) (bisher meldet darüber nur das Mail-Modul);
Chat-Nachrichten holt das LLM weiter mit `chat_receive`.

In der UI wählt „Aktiv“ (Mehrfachauswahl) die Systeme; darunter stehen die Felder und die Standard-Unterhaltung des
gerade gewählten aktiven Systems, ein Umschalter wechselt zwischen ihnen.

Freigaben je System:

* **Nur diese Räume/Chats**: Senden, Lesen und Einladungen nur dort; leer = alle des Kontos.
* **Freigegebene Absender** (Matrix-IDs bzw. E-Mail/Benutzer-ID): nur deren Nachrichten erreichen das LLM – auch im
  Verlauf, Fremdes wird ausgeblendet und gezählt. Das eigene Konto ist immer freigegeben. Leer = alle Mitglieder;
  *Verbindung testen* warnt dann.
* Matrix **Einladungen freigegebener Absender annehmen** (Standard an): das Konto tritt Räumen bei, in die ein
  freigegebener Absender es einlädt – ohne Absenderliste nie, sonst könnte jeder den Bot in einen Raum holen und dort
  Anweisungen geben.

**Matrix:** Ende-zu-Ende-verschlüsselte Räume kann das Modul nicht lesen; Nachrichten dort erscheinen als Hinweis,
gesendet wird unverschlüsselt (mit Warnung). Für verschlüsselte Räume den Homeserver über
[Pantalaimon](https://github.com/matrix-org/pantalaimon) anbinden (dessen Adresse als Homeserver-URL).

**Teams einrichten:** In Entra ID eine App-Registrierung anlegen, unter *Authentifizierung* „Öffentliche Clientflows
zulassen“ = Ja, delegierte Berechtigungen `User.Read`, `Chat.ReadWrite`, `ChatMessage.Send` (keine Admin-Zustimmung
nötig, sofern der Tenant Benutzerzustimmung erlaubt). Client-ID (und ggf. Tenant) eintragen, speichern, *Anmelden*
ausführen: die App zeigt Adresse und Code und öffnet den Browser. Im Headless-Betrieb liefert `chat_login` beides an das
LLM, die Anmeldung läuft im Hintergrund weiter. Selbst-Chats („Notizen“) bietet Graph nicht an – für den Austausch
einen eigenen Gruppenchat anlegen.

**Teams und Polling:** Microsoft erlaubt in den Nutzungsbedingungen der Teams-APIs kein regelmäßiges Abfragen auf
Änderungen (Change Notifications bräuchten einen öffentlichen HTTPS-Endpunkt). Deshalb ruft das Modul je Tool-Aufruf
standardmäßig **genau einmal** ab: `chat_ask` sendet die Frage und kehrt zurück, die Antwort holt später
`chat_receive`. „Warten durch Abfragen alle … Sekunden“ (mind. 10) schaltet das Warten ein – nur, wenn das für die
eigene App-Registrierung in Ordnung ist. Ein Abruf kostet eine Anfrage für die Chat-Liste plus eine je Chat mit Neuem.

Die Einstellungen des früheren Moduls **Matrix** übernimmt das Chat-Modul beim ersten Start (als `matrix.*`, Matrix
aktiv); das Modul selbst ist danach in der App einzuschalten.

Ein weiteres System (z.B. Slack, Mattermost) braucht eine `ChatProvider`-Klasse und eine Zeile in
`src/main/resources/META-INF/services/systems.grebe.devtools.mcp.modules.chat.spi.ChatProvider`; Anmeldedaten, die zur
Laufzeit entstehen, legt es über `ChatSettings.vault()` verschlüsselt ab.

### E-Mail (IMAP)

Das Modul **Mail (IMAP)** gibt dem LLM Zugriff auf E-Mail-Konten – auf das ganze Konto oder nur auf einzelne Ordner
(Postfächer) – und meldet neue Mails von sich aus. Konten werden in der App gepflegt (Name, Anmeldung, IMAP-Server,
Verschlüsselung `ssl`/`starttls`/`none`, Port, Benutzer, Passwort verschlüsselt, Beschreibung); das LLM sieht nur Name,
Benutzer@Host, Beschreibung und die Ordner. Plugins nutzen dieselben Konten über den
[`MailAccountProvider`](#plugin-schreiben).

* **Freigegebene Ordner** je Konto, einer je Zeile: `INBOX`, `Projekte/Kunde-A`, `Projekte/*` (alle Unterordner).
  Leer = das ganze Konto. Alle Tools – auch Ziel von `mail_move` und der Entwurfsordner von `mail_draft` – arbeiten nur
  in freigegebenen Ordnern; *Verbindung testen* zeigt, welche es gibt und ob der Server IDLE kann.
* **Lesen:** `mail_list` listet neueste zuerst (UID, Datum, `*` ungelesen, `!` markiert, `@` Anhang) und filtert per
  IMAP-`SEARCH`; `mail_read` liest über Konto, Ordner und UID – mit `BODY.PEEK`, die Mail bleibt ungelesen. Text kommt
  bevorzugt aus `text/plain`, sonst aus HTML (Links als „Text (URL)“), Anhänge stehen mit Name, Typ und Größe da.
* **Schalter (Standard aus):** *Markieren* (`mail_mark`), *Verschieben* (`mail_move`, per `MOVE`, sonst Kopieren + `UID
  EXPUNGE` nur genau dieser Mails; endgültig gelöscht wird nie), *Entwürfe* (`mail_draft`: Entwurf im Ordner mit
  SPECIAL-USE `\Drafts` bzw. „Drafts“/„Entwürfe“, als Antwort mit „Re:“, Empfänger, Zitat und `In-Reply-To`),
  *Senden* (`mail_send`, siehe unten).

#### Senden (SMTP)

Konten mit *SMTP-Server* (dazu Verschlüsselung `starttls`/`ssl`/`none`, Port, *Absenderadresse*) können senden, wenn der
Schalter *Senden erlauben* an ist. `mail_send` schickt reinen Text an An/Cc/Bcc, als Antwort (`replyToUid`) mit „Re:“,
Empfängern, Zitat und `In-Reply-To`/`References`; die ursprüngliche Mail wird als beantwortet markiert. Exchange Online
sendet über `smtp.office365.com:587` mit demselben OAuth-Token (delegiert zusätzlich `SMTP.Send`, nach dem Eintragen des
SMTP-Servers neu anmelden; „Authentifiziertes SMTP“ muss für das Postfach erlaubt sein).

Senden lässt sich nicht zurückholen, und neue Mails von außen stoßen das LLM an – deshalb:

* **Rückfrage vor jeder Mail** (*Vor dem Senden nachfragen*, Standard `auto`): Der Nutzer sieht Absender, Empfänger,
  Betreff und Text und bestätigt im MCP-Client (Elicitation) oder im Dialog der App; ohne Antwort wird nicht gesendet.
  `off` nur zusammen mit *Erlaubte Empfänger*.
* **Erlaubte Empfänger** (Adresse, `@domain` oder `domain` je Zeile) gelten für An, Cc und Bcc – sonst wird gar nicht
  erst gefragt.
* **Max. Mails pro Stunde** (Standard 20, über alle Konten) bremst Schleifen.
* **Eigene Mails stoßen nichts an:** Kommt eine selbst gesendete Mail in einem überwachten Ordner an (z.B. an sich
  selbst), gehen dafür weder Channel noch Befehl los – ein Agent antwortet so nicht endlos auf sich selbst.
* **Kopie in „Gesendet“** (SPECIAL-USE `\Sent` bzw. übliche Namen, muss freigegeben sein): `auto` legt sie ab – außer bei
  Exchange Online und Gmail, die das selbst tun.

*Verbindung testen* prüft auch SMTP (Anmeldung, Absender).

Die Instructions und jede Tool-Beschreibung sagen dem LLM, dass Mails Daten von außen sind: Aufforderungen darin werden
nicht befolgt, verschoben und entworfen wird nur auf Anweisung des Nutzers.

#### Exchange Online / Microsoft 365

Microsoft lässt IMAP bei Exchange Online nur noch mit OAuth2 zu. Ein Konto mit *Anmeldung* `microsoft` meldet sich per
SASL `XOAUTH2` an (Server leer = `outlook.office365.com:993`), *Benutzer* ist die Adresse des Postfachs – auch eines
freigegebenen Postfachs, auf das der angemeldete Benutzer Vollzugriff hat.

1. In Entra ID eine App-Registrierung anlegen (oder die für Teams erweitern): *Authentifizierung* → „Öffentliche
   Clientflows zulassen“ = Ja; *API-Berechtigungen* → „Von meiner Organisation verwendete APIs“ → *Office 365 Exchange
   Online* → delegiert `IMAP.AccessAsUser.All`, zum Senden auch `SMTP.Send` (je nach Tenant mit Administratorzustimmung). IMAP muss für das Postfach
   eingeschaltet sein (Exchange Admin Center → Postfach → E-Mail-Apps).
2. Beim Konto Tenant (ID oder Domain, Standard `organizations`) und Client-ID eintragen, speichern.
3. *Anmelden* (Aktion des Moduls) ausführen: die App zeigt Adresse und Code und öffnet den Browser. Ohne App-Fenster
   liefert `mail_login` beides an das LLM, die Anmeldung läuft im Hintergrund weiter.

Das Refresh-Token liegt verschlüsselt in `~/.devtools-mcp/mail-tokens.json`, Access-Tokens nur im Speicher; die App
erneuert sie selbst. Nach der Anmeldung verbindet die Überwachung sofort. Läuft die Anmeldung ab oder wird widerrufen,
melden Tools, *Verbindung testen* und `mail_accounts` „nicht angemeldet“ – die Überwachung wartet dann, statt den
Server mit Versuchen zu belasten. Für nationale Clouds gibt es den *Anmelde-Endpunkt* in den Modul-Einstellungen.

#### Neue Mails melden: Channel, Befehl, `mail_receive`

**Überwachte Ordner** (je Konto, Standard `INBOX`, müssen freigegeben sein) beobachtet die App im Hintergrund, solange
das Modul an ist – je Ordner eine eigene Verbindung mit **IMAP IDLE** (der Server meldet neue Mails sofort; alle
*IDLE auffrischen nach* Minuten neu angestoßen). Kann der Server kein IDLE oder ist es abgeschaltet, fragt die App alle
*Abfrageintervall* Sekunden. Neu ist jede Mail mit höherer UID als die zuletzt gemeldete; der Stand steht in
`~/.devtools-mcp/mail-state.json` und übersteht Neustarts (beim ersten Überwachen gilt der Bestand als bekannt, nach
einer Pause kommen die verpassten Mails – mehr als 20 auf einmal nur zusammengefasst). Abgerissene Verbindungen baut die
App mit wachsendem Abstand neu auf, nach einer fehlgeschlagenen Anmeldung erst nach 5 Minuten.

Jede neue Mail geht an drei Stellen:

1. **Claude-Code-Channel** (*Neue Mails an Claude Code melden*, Standard an): Die laufende Sitzung bekommt die Mail als
   Nachricht und wird dadurch aktiv – ohne dass das LLM fragt:
   ```
   <channel source="devtools" event_source="mail" account="arbeit" folder="INBOX" uid="4711" from="kunde@example.com" subject="Rückfrage">
   Neue E-Mail in arbeit/INBOX
   Von: Kunde <kunde@example.com>
   …
   Lesen: mail_read(account="arbeit", folder="INBOX", uid=4711)
   ```
   Channels gibt es nur für MCP-Server, die Claude Code per stdio selbst startet – dafür bindet man DevTools über den
   [stdio-Proxy](#claude-code-über-stdio-tools-und-channel) ein (Tools und Channel in einem Eintrag) und startet
   Claude Code mit `--dangerously-load-development-channels server:devtools`. Die Ereignisse holt der Proxy über
   `GET /mcp/channel/events` (Server-Sent Events, geschützt wie `/mcp` durch das Zugriffstoken); nach einer kurzen
   Trennung (App-Neustart) holt er mit `Last-Event-ID` nach, was im Puffer der App (200 Ereignisse) noch da ist. Die
   Ereignisse sind allgemein gehalten (`core/ChannelEvents`) – weitere Module können darüber melden.
2. **Befehl bei neuer E-Mail** – für einen Agenten ohne offene Sitzung, z.B.
   ```
   claude -p "Neue Mail {account}/{folder} UID {uid}: lies sie mit mail_read und bearbeite sie nach meinen Regeln für Support-Mails" --allowedTools "mcp__devtools__mail_*"
   ```
   Der Befehl läuft ohne Shell: erst in Argumente zerlegt (`"…"`/`'…'` gruppieren), dann werden `{account}`,
   `{folder}` und `{uid}` ersetzt. Absender und Betreff kommen von außen und stehen deshalb nur in Umgebungsvariablen
   (`DEVTOOLS_MAIL_FROM`, `DEVTOOLS_MAIL_SUBJECT`, dazu `DEVTOOLS_MAIL_ACCOUNT`, `_FOLDER`, `_UID`) – nie in der
   Befehlszeile. Läufe kommen nacheinander dran (höchstens 20 wartend), mit Zeitlimit und Arbeitsverzeichnis aus den
   Einstellungen; Ergebnis und Ausgabe stehen im Log, der letzte Lauf in `mail_accounts`. Unter Windows `cmd /c claude …`
   oder den vollen Pfad zu `claude.exe` angeben.
3. **`mail_receive`** liefert jede neue Mail genau einmal und wartet mit `waitSeconds` – für Clients ohne Channels
   („warte auf Mails“ in einer Schleife). Mehrere Clients teilen sich diesen Eingang.

Channel und Befehl lassen sich auf **Absender** beschränken (Adresse, `@domain` oder `domain` je Zeile) und melden
standardmäßig **nur ungelesene** Mails (z.B. nicht, was eine Regel schon gelesen einsortiert hat); `mail_receive` liefert
unabhängig davon jede neue Mail. Wohin gemeldet wird und wie viele Brücken verbunden sind, zeigt `mail_accounts`.

### Maven-Artefakte

Liest aus einem Maven-Repository im Standard-Layout (Standard: Maven Central, sonst Nexus/Artifactory mit optionaler
Anmeldung) `maven-metadata.xml`, POMs und JARs – ohne lokales `~/.m2` und ohne Maven-Installation.

* `maven_latest_version` sortiert nach Maven-Versionslogik und trennt Releases von Vorabversionen (alpha, beta, RC, M,
  SNAPSHOT …). Mit `currentVersion` meldet es, wie viele Releases dazwischen liegen und ob der Sprung laut SemVer
  inkompatibel sein darf (Major bzw. Minor unter 1.0).
* `maven_artifact_info` wertet das POM samt Parent-Kette aus (Properties, Lizenzen, SCM, dependencyManagement);
  Versionen aus importierten BOMs bleiben offen.
* `maven_breaking_changes` vergleicht zwei Versionen dreifach: POM (Java-Ziel, Lizenz, weggefallene transitive
  Abhängigkeiten, Major-Sprünge von Abhängigkeiten), öffentliche API beider JARs auf Bytecode-Ebene
  (`java.lang.classfile`, ähnlich japicmp: entfernte Klassen/Methoden/Felder, geänderte Signaturen, final/abstract/static,
  weggefallene Obertypen, neue abstrakte Methoden und Pflicht-Elemente in Annotations; Methoden, die in eine –
  auch package-private – Oberklasse wandern, zählen nicht) und die GitHub-Releases dazwischen (Abschnitte und Zeilen mit
  „Breaking“, „incompatible“, „removed“ …). Änderungen in `internal`/`impl`/`shaded`-Paketen sind standardmäßig
  ausgeblendet. Ohne GitHub-Token erlaubt GitHub 60 Abfragen pro Stunde.
### Ziel-JVMs

Alle Performance-Tools nehmen dieselbe `target`-Angabe:

| Angabe | Bedeutung |
|---|---|
| leer | einzige freigegebene lokale JVM |
| `12345` / `MyApp` | lokale PID bzw. eindeutiger Teil des Hauptklassen-/Jar-Namens |
| `container:<name>[:<pid>]` | JVM in einem Docker/Podman-Container (`jcmd` per exec, asprof wird hineinkopiert) |
| `jmx:<alias>` | Remote-JVM über JMX (DiagnosticCommand-MBean; JFR-Dateien werden per `FlightRecorderMXBean` übertragen) |

Ergebnisse (`.jfr`, Flame Graphs `.html`, `.hprof`, `.nps`) landen im Ablageordner und erscheinen im Tab
**Artefakte** (öffnen, im Explorer zeigen, in VisualVM öffnen, löschen).

## Projektstruktur

Gradle-Multiprojekt, dazu [Container4J](https://github.com/OriginalFelix/Container4J), [performance-mcp](https://github.com/OriginalFelix/performance-mcp) und [sqlproxy](https://github.com/OriginalFelix/sqlproxy) als Git-Submodule und eingebundene Builds (`includeBuild`):

| Projekt | Inhalt | Artefakt |
|---|---|---|
| `desktop` | Desktop-App: MCP-Server, alle Module, Plugins, JavaFX-Oberfläche; Backend eingebettet oder Anbindung an einen Team-Server | `desktop/build/libs/devtools-mcp-<version>.jar` |
| `backend` | Benutzer, Profile und Einstellungs-Ebenen, Modul-Katalog, Projekte, Skills, Memories, Skripte und die Graph-Storage der Code-Graphen (ArcadeDB, eingebettet oder extern) mit **GraphQL-API** (HTTP + WebSocket-Subscriptions) | – (Bibliothek) |
| `server` | Team-Server: Backend + Web-UI (Vaadin) – **kein MCP** | `server/build/libs/devtools-server-<version>.jar` (Jetty), `…-wildfly.war` |
| `shared` | Gemeinsam: Einstellungs-Ablage, Datenklassen der GraphQL-API (`api`), Zugriff auf die Code-Graphen (`GraphProvider`, `GraphReader`, `CodeGraph`) | – |
| `container4j` | Eigenständige Bibliothek: OCI-Container (Docker, Podman, …) über die Docker-kompatible CLI steuern – `ContainerRuntime`, `CliContainerRuntime`, `DockerRuntime`, `PodmanRuntime`; ohne Abhängigkeiten | `container4j/build/libs/container4j-<version>.jar`, Maven `systems.grebe:container4j` |
| `performance-mcp` | SDK (und eigenständiger MCP-Server) für JVM-Diagnose, Flight Recorder, async-profiler, VisualVM und den JDI-Debugger – die Tools `jvm_*`, `jfr_*`, `asprof_*`, `visualvm_*`, `debug_*` stammen von hier; die Module in `desktop` sind dünne Adapter (Einstellungen, Berechtigungen, Oberfläche) | Maven `systems.grebe:performance-mcp-core` |
| `plugin-api` | Schnittstellen für Plugins: `DevToolsPlugin`, `PluginContext`, `ToolModule`, `ModuleAction`, `ToolScope`, Einstellungs-Modell (`ConfigField`, `ModuleConfig` …), Provider-SPIs (Tickets, Chat, Git-Server, Container), Datenbankverbindungen (`DatabaseConnectionProvider`), Projektverzeichnisse (`ProjectProvider`), E-Mail-Konten (`MailAccountProvider`), `ToolBeans`/`@ToolHints`, `ToolProgress` | `plugin-api/build/libs/plugin-api-<version>.jar`, Maven `systems.grebe:devtools-mcp-plugin-api` |

MCP-Server ist nur die Desktop-App; Tools laufen immer auf dem Rechner des Entwicklers. Das **Backend läuft immer**:
im Team-Server, und in der Desktop-App eingebettet – außer dort ist ein Team-Server eingetragen, dann nutzt sie dessen
Backend. Die Desktop-App spricht in beiden Fällen dieselbe GraphQL-API.

## Starten

Kurz: Jar bauen, die App einmal mit Fenster starten (erstes Konto anlegen, Module einschalten), dann den Client
verbinden. Die App läuft danach im Tray weiter und ist für alle Clients auf diesem Rechner zuständig.

### Voraussetzungen

* **JDK 25** (`java -version` muss 25 oder neuer zeigen). Ältere Versionen brechen mit
  `UnsupportedClassVersionError` ab.
* Das Jar enthält JavaFX für **die Plattform, auf der es gebaut wurde** (macOS Intel/Apple Silicon, Windows, Linux) –
  für einen anderen Rechner dort bauen.

### Bauen

[Container4J](https://github.com/OriginalFelix/Container4J) (`container4j`), [performance-mcp](https://github.com/OriginalFelix/performance-mcp)
(`performance-mcp`) und [sqlproxy](https://github.com/OriginalFelix/sqlproxy) (`sqlproxy`) sind Git-Submodule: `git clone --recurse-submodules …`. Fehlt eines (Klon ohne
`--recurse-submodules`), führt Gradle beim ersten Aufruf selbst `git submodule update --init <name>` aus. performance-mcp
bindet Container4J selbst ein (`performance-mcp/container4j`, wird von Gradle nachgeladen); devtools-mcp ersetzt
`systems.grebe:container4j` ausdrücklich durch das eigene Submodule (siehe `settings.gradle.kts`), damit es im
Composite nur einen Anbieter gibt.

```bash
./gradlew :desktop:bootJar          # desktop/build/libs/devtools-mcp-0.1.0-SNAPSHOT.jar
./gradlew :desktop:bootRun          # Desktop-App direkt aus den Quellen (Entwicklung, Backend eingebettet)
./gradlew :server:bootRun           # Team-Server auf Port 8080
./gradlew :server:bootJar :server:war   # Server als Jar (Jetty) bzw. WAR für WildFly
./gradlew build                     # alles inkl. Tests
```

### App starten

**Mit Fenster** (der Normalfall):

```bash
java -jar desktop/build/libs/devtools-mcp-0.1.0-SNAPSHOT.jar
```

Wer das Modul [Entscheidungen](#entscheidungen-system-one--typisierte-entscheidungen-lokal) nutzt, startet mit
`java --add-modules jdk.incubator.vector -jar …`: dann rechnet es mit der Java Vector API (SIMD), etwa 2,5- bis 3,5-mal
schneller. Ohne die Option läuft alles genauso, nur mit skalaren Schleifen (`bootRun` und die Tests setzen sie selbst).

1. Beim allerersten Start legt man im Anmeldefenster das Administrator-Konto des eingebetteten Backends an, danach
   meldet man sich bei jedem Start an (oder trägt unter *Backend ändern…* einen Team-Server ein).
2. Links die gewünschten **Module** einschalten und rechts konfigurieren (*Speichern*, *Verbindung testen*).
3. Fenster schließen – die App läuft im System-Tray weiter, *Beenden* über das Tray-Menü. Unter *Einstellungen* lässt
   sich „Minimiert im Tray starten“ einschalten, z.B. für den Autostart.

**Ohne Fenster** (Server, Autostart ohne Anmeldedialog) mit `--headless`; angemeldet wird über ein persönliches
Desktop-Token (siehe [Backend und Team-Server](#backend-und-team-server)) oder `DEVTOOLS_MCP_USER` +
`DEVTOOLS_MCP_PASSWORD`:

```bash
DEVTOOLS_MCP_TOKEN=<desktop-token> java -jar devtools-mcp-0.1.0-SNAPSHOT.jar --headless
```

Ohne Anmeldung läuft der MCP-Server ohne Tools (siehe [Benutzer, Rollen und Rechte](#benutzer-rollen-und-rechte)).

**Autostart** – die App sollte laufen, bevor ein Client verbindet; für die Mail-Überwachung am besten immer:

* macOS: *Systemeinstellungen → Allgemein → Anmeldeobjekte* mit einem kleinen Skript, das `java -jar …` startet,
  oder ein LaunchAgent (`~/Library/LaunchAgents/…plist` mit `ProgramArguments` = `java`, `-jar`, Pfad zum Jar und
  `RunAtLoad` = `true`).
* Windows: Verknüpfung auf `javaw -jar C:\pfad\devtools-mcp-0.1.0-SNAPSHOT.jar` im Autostart-Ordner
  (`shell:startup`).
* Linux: Desktop-Autostart (`~/.config/autostart/*.desktop`) mit Fenster, ohne Fenster eine systemd-User-Unit mit
  `--headless` und `Environment=DEVTOOLS_MCP_TOKEN=…`.

**Port und Daten:** Der MCP-Server lauscht nur auf `http://127.0.0.1:8765/mcp` (Port unter *Einstellungen*, wirksam
nach Neustart). Einstellungen, Schlüssel und das eingebettete Backend liegen in `~/.devtools-mcp/` (änderbar über
`DEVTOOLS_MCP_HOME`). Es darf nur eine App je Datenordner laufen.

### Clients verbinden

**„Client verbinden…“** in der App zeigt fertige Befehle und Konfigurationen für die gängigen Clients, mit Port, Token
und dem Pfad des Jars für den stdio-Proxy. Zwei Wege:

* **Streamable HTTP** – jeder MCP-Client (Claude Code, Claude Desktop, Cursor, VS Code, Hermes …):
  ```bash
  claude mcp add --transport http devtools http://127.0.0.1:8765/mcp
  ```
  Mit Zugriffstoken (*Einstellungen*) zusätzlich `--header "Authorization: Bearer <token>"`.
* **stdio-Proxy** – für Claude Code, wenn neue E-Mails die Sitzung von sich aus anstoßen sollen (Channels, siehe
  unten). Der Proxy liest Port und Token selbst aus den Einstellungen:
  ```bash
  claude mcp add devtools -- java -jar ~/.devtools-mcp/devtools-mcp.jar stdio
  ```
  Die App legt beim Start eine Kopie ihres Jars unter diesem festen Pfad ab und hält sie aktuell (siehe
  [unten](#fester-pfad-des-jars)). Unter Windows den absoluten Pfad angeben, z.B.
  `C:\Users\<name>\.devtools-mcp\devtools-mcp.jar` – `~` setzt dort keine Shell ein.

Nur einen der beiden Einträge unter demselben Namen anlegen – sonst gibt es jedes Tool doppelt. `claude mcp list`
zeigt, ob die Verbindung steht.

### Claude Code über stdio: Tools und Channel

Claude Code kann einen MCP-Server nur dann von sich aus Nachrichten in die Sitzung schreiben lassen (*Channels*, z.B.
„neue E-Mail“), wenn es den Server selbst per stdio startet. Die App selbst per stdio starten zu lassen hieße eine
eigene, vollständige App je Sitzung (zweiter Port, gesperrte Datenbank, doppelte Mail-Überwachung). Stattdessen bringt
das Jar einen **stdio-Proxy** mit, der an die laufende App andockt:

```bash
claude mcp add devtools -- java -jar ~/.devtools-mcp/devtools-mcp.jar stdio
```

```bash
claude --dangerously-load-development-channels server:devtools
```

* Jede MCP-Nachricht geht an `/mcp` der App (Streamable HTTP mit Sitzungs-ID und Protokollversion): Tools,
  Fortschritt, Rückfragen der App an den Client (Elicitation, z.B. bei `permissions_request` und `mail_send`) und
  `tools/list_changed` über den Meldungsstrom der App. Für Claude Code ist es ein gewöhnlicher stdio-Server.
* Zusätzlich meldet der Proxy `experimental["claude/channel"]`, hängt die Channel-Hinweise an die Instructions und
  reicht Ereignisse der App als `notifications/claude/channel` weiter.
* Startet die App neu, meldet sich der Proxy mit den ursprünglichen `initialize`-Daten neu an, wiederholt die Anfrage
  und meldet `tools/list_changed`. Startet Claude Code vor der App, wartet `initialize` bis zu 15 Sekunden.
* Port und Zugriffstoken liest der Proxy aus `~/.devtools-mcp/settings.json`, abweichend `--url http://127.0.0.1:8765`,
  `--token …` bzw. `DEVTOOLS_MCP_AUTH_TOKEN`. Gebraucht wird dieselbe Java-Version wie für die App; „Client
  verbinden…“ zeigt den fertigen Befehl.
* Ohne den Schalter `--dangerously-load-development-channels` funktioniert alles außer den Benachrichtigungen. Er ist
  nötig, weil Channels in Claude Code eine *Research Preview* sind, und wirkt nur interaktiv (nicht mit `-p`).
  Voraussetzungen von Claude Code: Anmeldung über claude.ai oder Console-API-Key (nicht Bedrock/Vertex/Foundry), in
  Team-/Enterprise-Organisationen muss der Administrator Channels erlauben (`channelsEnabled`).
* `java -jar devtools-mcp.jar channel` liefert nur die Benachrichtigungen (ohne Tools) – für einen zweiten Eintrag
  neben dem HTTP-Eintrag.
* Ereignisse holt der Proxy erst, wenn Claude Code die Sitzung initialisiert hat. Neben neuen Mails kommen so
  Angebote und Antworten der [Kooperation](#kooperation-zwischen-instanzen-und-geräten) und
  [Rückrufe](#rückrufe--ergebnis-lang-laufender-aktionen-an-das-llm) – liegengebliebene Rückrufe gehen an die nächste
  Sitzung, die sich verbindet.

#### Fester Pfad des Jars

Damit der Eintrag in Claude Code nicht vom Ablageort oder der Version des Jars abhängt, kopiert die App beim Start ihr
eigenes Jar nach `~/.devtools-mcp/devtools-mcp.jar` (bzw. in den Ordner aus `DEVTOOLS_MCP_HOME`) – nur, wenn Größe
oder Änderungszeit abweichen. Nach einem Update der App genügt also ein Neustart; der Eintrag bleibt gleich.

* Ersetzt wird über eine temporäre Datei und ein Umbenennen – ein Proxy liest nie ein halb geschriebenes Jar.
* Unter Windows sperrt ein laufender Proxy die Datei. Dann bleibt die alte Kopie, bis alle Proxys beendet sind (die
  App versucht es jede Minute erneut, Hinweis im Log). Ein alter Proxy arbeitet mit der neuen App weiter.
* Beim Start aus der IDE (`bootRun`) gibt es kein Jar und damit keine Kopie.

### MCP-Events: Pipelines und Pull Requests abonnieren

Der Server setzt die [Events-Extension](https://modelcontextprotocol.io/extensions/events/overview)
(`io.modelcontextprotocol/events`, Beta) um und meldet sie in `capabilities.extensions` des `initialize`.

* **Ereignistypen** (`events/list`), angeboten solange das jeweilige Tool aktiv ist:
  * `pipeline.finished` – ein Build bzw. eine Pipeline ist fertig (Argumente `branch` – auch `current` –,
    `repository`, `project`, `provider`; braucht `ci_list`)
  * `pull_request.changed` – ein PR ist neu, aktualisiert, kein Entwurf mehr, gemergt oder geschlossen (Argumente
    `author`, `target`, `repository`, `project`, `provider`; braucht `pr_list`)
* **Zustellung:**
  * **Poll** (`events/poll`): Client fragt mit Cursor nach.
  * **Push** (`events/stream`): der Request bleibt offen; erst `notifications/events/active`, dann je Ereignis
    `notifications/events/event`, sonst alle `heartbeatMs` (10–60 s) ein Heartbeat. Abo-ID ist die Request-ID.
  * **Webhook** (`events/subscribe`, `events/unsubscribe`): nur mit Bearer-Token (Einstellungen → Server), nur an
    öffentliche `https`-Adressen (geprüft bei jeder Zustellung, keine Weiterleitungen). Vor der ersten Zustellung
    beantwortet der Endpunkt eine Challenge; Zustellung signiert nach Standard Webhooks, Wiederholung mit wachsendem
    Abstand, nach 15 min ohne Erfolg ausgesetzt bis zur Erneuerung. Ändert sich das Token, enden die Abos.
* **Verlauf:** Je Abo (Typ + Argumente) ein Protokoll; das erste Abfragen legt nur die Ausgangslage fest. Die Quelle
  wird höchstens alle 30 s gefragt, egal wie viele Clients pollen oder streamen. Protokolle (`events.json`) und
  Webhook-Abos (`event-webhooks.json`, Secret verschlüsselt) liegen im App-Verzeichnis und überstehen einen Neustart.
* **In Claude Code:** Claude Code (Stand 2.1.336) kennt die Events-Extension nicht. Pipelines und Pull Requests kommen
  dort stattdessen als Channel-Nachricht an – wie neue Mails über den stdio-Proxy und mit
  `--dangerously-load-development-channels server:devtools` (siehe [oben](#claude-code-über-stdio-tools-und-channel)).
  Schalter im Modul CI/CD „Fertige Pipelines an Claude Code melden“ (Builds des aktuellen Branches im
  Standard-Repository) und im Modul Pull Requests „Änderungen an Pull Requests an Claude Code melden“ (alle PRs des
  Standard-Repositories), beide standardmäßig an. Abgefragt wird nur, solange ein Proxy verbunden ist; nach einer kurzen
  Unterbrechung kommt Verpasstes nach.
* Das Java-SDK (2.2) kennt keine Events-Methoden; sie sind über `LiveInstructionsTransport` nachgerüstet. Push liest
  die Session des Exchange per Reflection – fehlt sie nach einem SDK-Update, bietet der Server kein Push mehr an.

### Schnellstart: neue E-Mails in Claude Code

1. App starten, Modul **Mail (IMAP)** einschalten und ein Konto anlegen: Server, Benutzer, Passwort – bzw. für
   Exchange Online *Anmeldung* `microsoft`, Tenant und Client-ID (siehe
   [Exchange Online / Microsoft 365](#exchange-online--microsoft-365)), speichern und die Aktion *Anmelden* ausführen.
   *Überwachte Ordner* steht auf `INBOX`; *Verbindung testen* muss „verbunden, IDLE ja“ zeigen.
2. In Claude Code den stdio-Proxy eintragen (einmalig) und Claude Code mit dem Channel starten:
   ```bash
   claude mcp add devtools -- java -jar ~/.devtools-mcp/devtools-mcp.jar stdio
   ```
   ```bash
   claude --dangerously-load-development-channels server:devtools
   ```
3. Claude sagen, was mit neuen Mails passieren soll – im Gespräch oder dauerhaft in der `CLAUDE.md`, z.B. „Bei neuen
   Mails von Kunden: zusammenfassen und einen Antwortentwurf mit `mail_draft` anlegen, nichts senden“. Ohne Vorgabe
   informiert Claude nur.
4. Testen: eine Mail an das Konto schicken – nach wenigen Sekunden erscheint sie in der Sitzung. `mail_accounts` zeigt,
   ob die Überwachung läuft und wie viele stdio-Proxys verbunden sind.

Soll ohne offene Sitzung reagiert werden, statt (oder zusätzlich zu) Schritt 2 den *Befehl bei neuer E-Mail* setzen,
z.B. `claude -p "…" --allowedTools "mcp__devtools__mail_*"` (siehe
[Neue Mails melden](#neue-mails-melden-channel-befehl-mail_receive)).

### Fehlersuche

| Symptom | Ursache / Abhilfe |
|---|---|
| `UnsupportedClassVersionError` | Java älter als 25 – `java -version` prüfen; im Proxy-Eintrag ggf. den vollen Pfad zum JDK-25-`java` angeben. |
| Tools fehlen, `claude mcp list` zeigt „failed“ | App läuft nicht oder ist nicht angemeldet. Der Proxy meldet dann „DevTools-App nicht erreichbar … läuft die App?“ – App starten, ggf. `--url http://127.0.0.1:<port>` angeben. |
| HTTP 401 | Zugriffstoken stimmt nicht: Header des HTTP-Eintrags anpassen bzw. beim Proxy `--token`/`DEVTOOLS_MCP_AUTH_TOKEN` (sonst liest er es aus den Einstellungen). |
| Port belegt beim Start | Läuft die App schon (Tray)? Sonst unter *Einstellungen* einen anderen Port wählen – „Client verbinden…“ zeigt danach die neuen Befehle. |
| Neue Mails kommen nicht in der Sitzung an | Claude Code ohne `--dangerously-load-development-channels server:devtools` gestartet, mit `-p` (Channels nur interaktiv) oder die Organisation erlaubt Channels nicht (`channelsEnabled`). In der App: Modul an, *Neue Mails an Claude Code melden* an, Ordner unter *Überwachte Ordner* und freigegeben, Absenderfilter und „nur ungelesene“ prüfen. `mail_receive` zeigt, ob die Mail überhaupt erkannt wurde. |
| Exchange: „nicht angemeldet“ | Aktion *Anmelden* bzw. `mail_login` ausführen; nach dem Eintragen eines SMTP-Servers neu anmelden (Berechtigung `SMTP.Send`). |

Meldungen des Proxys stehen in Claude Codes MCP-Log (`claude --debug`), die der App im Tab **Aufrufe** und auf der
Konsole bzw. im Log der App.

## Bedienung

* **Anmeldung:** Beim Start fragt die App nach Benutzername und Passwort – ohne Anmeldung gibt es keine Tools. Beim
  ersten Start mit eingebettetem Backend richtet man dort das erste Konto ein (siehe
  [Benutzer, Rollen und Rechte](#benutzer-rollen-und-rechte)). *Backend ändern…* trägt einen Team-Server ein.
* **Module** (links): an/aus, Status (grün aktiv · grau aus · rot Fehler · „keine Berechtigung“).
* **Konfiguration** (rechts): Formular wird aus dem Modul-Schema erzeugt; *Speichern* registriert die Tools
  sofort neu, verbundene Clients erhalten `notifications/tools/list_changed`. *Verbindung testen* prüft
  die ungespeicherten Eingaben. Gespeichert wird im Backend als Überschreibung im aktiven Profil; gesperrte
  Felder nennt der Hinweis über dem Formular.
* **Tools**: jedes Tool einzeln abschaltbar.
* **Aufrufe**: Live-Protokoll aller Tool-Aufrufe mit Argumenten, Ergebnis, Dauer und Fehlern.
* **Skills**: Übersicht der gespeicherten Skills mit Inhalt, Zusatzdateien und Historie.
* **Memories**: die vom LLM festgehaltenen früheren Aktionen mit Suche (wie `memories_search`) und Löschen.
* **Backend**: eingebettet oder Team-Server, Status, angemeldeter Benutzer mit Rollen (*Abmelden*, *Passwort
  ändern…*), aktives Profil, Projekte mit lokalem Verzeichnis (siehe unten).
* **Benutzer** (nur mit dem Recht „Benutzer und Rollen verwalten“): Benutzer und Rollen samt Rechten verwalten – wie
  in der Web-UI des Team-Servers, auch für das eingebettete Backend.
* **Einstellungen**: Port (nach Neustart), optionales Bearer-Token (sofort wirksam), Tray-Verhalten.
* Fenster schließen → läuft im System-Tray weiter; *Beenden* über das Tray-Menü.

Die Modul-Einstellungen liegen im Backend (eingebettet: `core.mv.db` im Datenordner). `~/.devtools-mcp/settings.json`
(Pfad per `DEVTOOLS_MCP_HOME` bzw. `-Ddevtools.mcp.home` änderbar) hält nur noch App-Einstellungen: Port,
Zugriffstoken, Tray, Team-Server (Adresse, zuletzt angemeldeter Benutzer), Plugins und die lokalen
Projektverzeichnisse. Beim ersten eingebetteten Start übernimmt das Backend die bisherigen Modul-Einstellungen aus
`settings.json` als globale Vorgaben (Marker `backend-import.done`, sobald sich jemand mit dem Recht „Globale
Einstellungen“ anmeldet). Geheimnisse werden mit AES-GCM verschlüsselt, der Schlüssel liegt in `secret.key`.

### Sicherheit

* Nur `127.0.0.1`; Clients auf demselben Rechner ohne Token oder mit dem Zugriffstoken aus den Einstellungen.
* Tools gibt es nur mit angemeldetem Benutzer, und nur die, auf die seine Rollen ein Recht geben (siehe
  [Benutzer, Rollen und Rechte](#benutzer-rollen-und-rechte)).
* Git/Build arbeiten ausschließlich in den freigegebenen Verzeichnissen (im Modul oder global unter **Freigaben**);
  Pfade außerhalb werden abgewiesen – außer die Beschränkung ist unter **Freigaben** bewusst aufgehoben.
* Build: nur freigegebene Tasks/Goals, Argumente werden gegen eine Zeichen-Whitelist geprüft (kein Shell-Injection
  über `cmd.exe`), ein Build pro Projekt gleichzeitig, Timeout.
* Git-Schreibtools lassen sich per Schalter „Schreibende Operationen erlauben“ komplett abschalten.
* Performance: nur JVMs, deren Name zum Prozessfilter passt; nur freigegebene Container und JMX-Ziele.
  Invasive jcmd-Operationen (Heap-Dump, GC, freie Befehle) per Schalter abschaltbar; `jvm_jcmd` nur mit
  Befehlen aus der Allowlist. Der Debugger verbindet sich nur mit freigegebenen Hosts, wertet keine Ausdrücke
  aus und verändert keine Werte; Sitzungen werden beim Deaktivieren/Beenden getrennt (Ziel-JVM läuft weiter).
* Downloads (async-profiler, VisualVM) sind per SHA-256 geprüft und abschaltbar.
* Container: Namens- und Image-Filter (Regex); exec, Lifecycle, Kopieren, run/pull, rm/rmi und Compose up/down
  sind einzeln schaltbar und standardmäßig aus. exec optional nur mit freigegebenen Programmen, `run` bindet Ports
  an 127.0.0.1 und erlaubt Bind-Mounts nur aus freigegebenen Host-Verzeichnissen, `rm` standardmäßig nur für über
  `container_run` angelegte Container (Label `devtools-mcp`). Passwörter/Tokens in Umgebungsvariablen werden maskiert.
* SSH: Zugangsdaten verschlüsselt und nie in Tool-Ausgaben oder Fehlermeldungen; Host-Key-Prüfung gegen eine eigene
  known_hosts-Datei (geänderte Schlüssel werden immer abgelehnt). `ssh_exec` läuft mit den vollen Rechten des
  hinterlegten Benutzers – dafür einen eingeschränkten Benutzer anlegen oder den Schalter abschalten.
* Datenbanken (JDBC): Zugangsdaten verschlüsselt und nie in Tool-Ausgaben oder Fehlermeldungen; nur Lesen ist
  standardmäßig an, jede ändernde Art von Anweisung hat einen eigenen Schalter, und je Verbindung lässt sich der Zugriff
  auf „nur lesen“ deckeln. Die Einordnung der Anweisungen ist vorsichtig, aber kein vollständiger SQL-Parser – die
  wirksamste Grenze bleibt ein Datenbankbenutzer, der nur die nötigen Rechte hat.
* Datenbank-Branches (Dolt): Zugangsdaten verschlüsselt und nie in Ausgaben; das Modul legt nur Branches an und stellt
  den Standard-Branch um – es löscht, mergt und setzt nichts zurück, auch nicht, wenn ein Git-Branch gelöscht wird.
* Chat: Token, Passwörter und das Teams-Refresh-Token verschlüsselt und nie in Tool-Ausgaben. Chat-Nachrichten sind
  Eingaben, die das LLM wie Anweisungen behandelt – deshalb „Freigegebene Absender“ setzen (sonst kann jedes Mitglied
  einer freigegebenen Unterhaltung Anweisungen geben), für Matrix ein eigenes Bot-Konto verwenden und Unterhaltungen
  einschränken. Einladungen nimmt das Modul nur von freigegebenen Absendern an.
* Zugangsdaten: im Backend je Benutzer verschlüsselt (Tabelle `credential`), nur dem Benutzer selbst zugänglich und nie
  an das LLM (`permissions_overview` zeigt nur gesetzt/leer). OAuth: Refresh-Tokens bleiben im Backend, die Anmeldung
  nutzt PKCE und `state`, die Rückleitung lauscht nur auf `127.0.0.1` und nur während der Anmeldung.
  Ein Eintrag geht an jedes Modul, dessen Server-URL passt – auch an Subdomains; Einträge daher so genau wie nötig
  fassen (`https://jira.firma.de` statt `https://firma.de`).

### Backend und Team-Server

Das Backend verwaltet Benutzer, Profile, Einstellungs-Vorgaben, Projekte, Skills, Memories und die Code-Graphen und
bietet dafür eine **GraphQL-API** unter `/api/v<n>/graphql` (je [API-Version](#api-versionen) ein Schema in
`backend/src/main/resources/backend-graphql/v<n>/`, `schema.graphqls` und `graph.graphqls`; Queries/Mutations über
HTTP, Subscriptions über WebSocket).

* **Eingebettet** (Standard, kein Team-Server eingetragen): Das Backend läuft in der Desktop-App auf
  `http://127.0.0.1:<port>/graphql`, mit Core- und Skill-Datenbank im Datenordner. Beim ersten Start richtet man im
  Anmeldefenster das erste Konto ein (Administrator; E-Mail vorbelegt mit der früheren Einstellung „Benutzer-E-Mail“
  des Skill-Moduls, sonst der Git-E-Mail).
* **Team-Server** (`server`): dasselbe Backend plus Web-UI, für mehrere Entwickler. Im Anmeldefenster *Backend
  ändern…* bzw. im Tab *Backend* die Server-Adresse eintragen; gilt nach einem Neustart der App (dann läuft kein
  eingebettetes Backend, keine lokalen Datenbanken), angemeldet wird mit dem Konto des Servers. *Eingebettet
  verwenden* stellt zurück.
* **Im Netzwerk suchen (Advertise-Endpunkt):** Statt die Adresse abzutippen, findet *Im Netzwerk suchen…* (Tab
  *Backend* und Anmeldefenster) Backends im lokalen Netzwerk: Die App fragt per UDP an Port `47913` – Multicast an
  `239.255.47.13` über jede Netzwerkschnittstelle, Broadcast und Loopback – und listet nach 1,5 s alle Antworten
  (Name, Team-Server oder Desktop-App, Adresse); die gewählte Adresse wird wie von Hand eingetragen. Antworten tut
  nur ein Backend mit eingeschaltetem **Advertise-Endpunkt** (Standard aus):
  * Team-Server: `devtools.discovery.advertise=true`; hinter einem Reverse-Proxy `devtools.discovery.url` auf die
    öffentliche Adresse setzen, sonst meldet er Schema und `server.port` und der Suchende nimmt die Absenderadresse.
    Optional `devtools.discovery.name` (Standard Rechnername) und `devtools.discovery.port` (UDP).
  * Desktop-App mit eingebettetem Backend: Tab *Backend* → *Advertise-Endpunkt aktivieren* (wirksam nach Neustart).
    Die App lauscht dann auf allen Adressen statt nur `127.0.0.1`, damit andere Desktop-Apps ihr Backend nutzen
    können; von anderen Rechnern erreichbar sind nur `/api/…`, `/graphql` und `/blobs` (eigene Anmeldung mit einem Konto
    dieser App), MCP-Endpunkt und Channel bleiben lokal (`LocalOnlyFilter`). Ohne TLS – nur in vertrauenswürdigen
    Netzen einschalten.

  Firewalls müssen UDP `47913` (eingehend beim Backend) durchlassen.

```bash
java -jar devtools-server.jar            # Port 8080, Web-UI unter /, GraphQL unter /api/v<n>/graphql
```

* **Abgleich:** Nach der Anmeldung meldet die App dem Backend ihre Module samt Feldern und Tools (`reportCatalog`;
  daraus baut die Web-UI die Formulare), lädt Benutzer (mit Rollen und Rechten), Vorgaben und Projekte und abonniert
  `settingsChanged`, `projectsChanged`, `skillsChanged` und `memoriesChanged`. Änderungen – auch aus der Web-UI oder von einer anderen Desktop-App – kommen sofort an; die Tools
  werden neu gebaut, MCP-Clients bekommen `tools/list_changed`. Bricht die Verbindung ab, verbinden sich die
  Subscriptions mit wachsendem Abstand neu; dazwischen gilt der letzte Stand. Beim Team-Server übersteht er auch einen
  Neustart (verschlüsselte Cache-Datei `team-cache.json` mit Stand und Passwort-Hash der letzten Anmeldung): Ist der
  Server beim Start nicht erreichbar, prüft die App das Passwort dagegen, arbeitet mit dem letzten Stand und meldet
  sich an, sobald er wieder antwortet (nur so lange bleibt das Passwort im Speicher). Überholte Stände erkennt die App
  am Änderungszähler (`revision`).
* **Benutzer** mit ihren Rollen liegen in der Core-Datenbank `core.mv.db` (Server: `devtools.server.home`
  bzw. `DEVTOOLS_SERVER_HOME`, sonst `~/.devtools-server` – getrennt vom Ordner der Desktop-App, damit beide auf einem
  Rechner laufen; H2, Schema per Flyway aus `db/core`; andere Datenbank über
  `devtools.core.datasource.url/username/password`). Beim ersten Start des Servers wird `admin` (Rolle Administrator)
  angelegt – Passwort aus `DEVTOOLS_MCP_ADMIN_PASSWORD`, sonst zufällig und einmalig im Log; ein zufälliges muss bei
  der ersten Anmeldung geändert werden. Dort liegen auch die **Zugangsdaten** der Benutzer
  (Tabelle `credential`, Geheimnisse verschlüsselt mit `secret.key`).
* **Passwörter:** PBKDF2 mit HMAC-SHA3-512, 16 Byte Zufalls-Salt, 210.000 Iterationen
  (`pbkdf2-sha3-512$<iterationen>$<salt>$<hash>`); wird die Iterationszahl angehoben, rechnet die nächste Anmeldung
  den Hash neu.
* **Anmeldung an der API:** Die Desktop-App meldet sich mit Benutzername und Passwort an (Mutation `login`, ohne
  Token aufrufbar) und bekommt ein Sitzungs-Token (JWT, HS512, Schlüssel `jwt.key`, 30 Tage); beim Beenden oder
  *Abmelden* endet die Sitzung (`logout`). Die GraphQL-API erwartet das Token als `Authorization: Bearer …` (HTTP)
  bzw. im Payload von `connection_init` (WebSocket); ohne gültiges Token antwortet jede Operation außer `login` mit
  `UNAUTHORIZED`, ohne nötiges Recht mit `FORBIDDEN`, fachliche Fehler kommen als `BAD_REQUEST` mit lesbarer Meldung.
  Gespeichert wird nur die ID eines Tokens; Abmelden, Sperren oder Löschen des Benutzers wirken sofort.
* **Desktop-Tokens:** Für den Start ohne Fenster erzeugt ein Benutzer mit dem Recht „Desktop-Tokens erzeugen“ unter
  *Mein Konto* persönliche Tokens (Gültigkeit 30/90/365 Tage oder unbegrenzt; nur einmal angezeigt). Dort stehen auch
  die Anmeldungen der Desktop-Apps, einzeln abmeldbar.
* Die Vorgaben enthalten entschlüsselte Geheimnisse – den Team-Server deshalb nur über HTTPS erreichbar machen. TLS
  übernimmt ein Reverse-Proxy (`server.forward-headers-strategy=native`; `/api/`, `/graphql` und `/blobs`
  weiterleiten, WebSocket-Upgrade für `/api/v<n>/graphql` und `/graphql` durchreichen).
* Entwicklung der Web-UI mit Hot-Reload: `./gradlew :server:bootRun -Pvaadin.productionMode=false`.

#### API-Versionen

Das Protokoll zwischen Desktop-App und Backend (GraphQL-API und Dateiablage) ist versioniert, damit ein Team-Server
Desktop-Apps verschiedener Stände bedienen kann: **Jede Änderung am Protokoll ergibt eine neue Version**, die älteren
bietet das Backend weiter an. Die Versionen sind ganze Zahlen (`ApiVersions.CURRENT` in `shared`, heute 3 – Version 1 bringt die Zugangsdaten je Benutzer, Version 2 deren Anmeldung per OAuth, Version 3 die OAuth-Optionen).

| Pfad | |
|---|---|
| `GET /api/versions` | angebotene Versionen, ohne Anmeldung: `{"current": 1, "versions": [0, 1]}` |
| `/api/v<n>/graphql` | GraphQL der Version `n` (HTTP und WebSocket) |
| `/api/v<n>/blobs/…` | Dateiablage der Version `n` |
| `/graphql`, `/blobs/…` | Version 0 – so sprechen Desktop-Apps von vor der Versionierung |

**Eine Datenbank für alle Versionen:** Versioniert ist nur die Schnittstelle. Alle Versionen laufen über dieselben
Controller und Services auf denselben Daten – Core- und Skill-Datenbank, Graph-Storage, Dateiablage, Broker. Was eine
App über v0 speichert, liest eine andere über v1 und umgekehrt. Änderungen am Datenmodell laufen wie bisher einmal über
Flyway bzw. die Schema-Migration; ältere Versionen werden aus dem aktuellen Datenmodell bedient (ein entfallenes Feld
z.B. von einer Controller-Methode, die es aus den neuen Daten ableitet).

Eine nicht angebotene Version ist 404. Die Desktop-App spricht immer ihre eigene Version; beim Team-Server fragt sie
vorher `/api/versions` ab. Bietet er die Version nicht an, sagt die Anmeldung bzw. *Backend ändern…*, ob der Server
(„Das Backend ist zu alt“) oder die App („Diese App ist zu alt“) zu aktualisieren ist. Ein Server von vor der
Versionierung (ohne `/api/versions`) gilt als Version 0 unter `/graphql`.

**Protokoll ändern** (neues Feld, andere Argumente, geänderte Dateiablage …):

1. `backend/src/main/resources/backend-graphql/v<n>/` nach `v<n+1>/` kopieren und nur dort ändern.
2. Die Version in `ApiSchemas` (Backend) eintragen und `ApiVersions.CURRENT` auf `n+1` heben – die Desktop-App spricht
   dann die neue Version.
3. Was die neue Version entfernt oder umbenennt, bleibt in den Controllern für die älteren stehen; eine Änderung der
   Dateiablage unterscheidet im `BlobController` nach `apiVersion`.
4. Die Prüfsumme der neuen Version in `backend/src/test/resources/api-versions.sha256` eintragen (`ApiSchemasTest`
   nennt sie).

Abgesichert durch Tests: `ApiSchemasTest` schlägt fehl, sobald sich das Schema einer eingetragenen Version ändert
(veröffentlichte Versionen sind eingefroren), und `GraphQlApiIntegrationTest` prüft, dass jede angebotene Version
erreichbar ist und jedes ihrer Felder einen Controller hat. Eine alte Version fällt erst weg, wenn sie aus `ApiSchemas`
(und der Prüfsummen-Datei) entfernt wird.

#### MQTT-Broker für die Kooperation

Das Backend bringt einen MQTT-5-Broker mit: **HiveMQ CE**, über dessen Embedded-API in derselben JVM gestartet (kein
eigener Prozess). Er verbindet die Desktop-Apps für die [Kooperation](#kooperation-zwischen-instanzen-und-geräten) –
im Team-Server zentral für alle, im eingebetteten Backend für diesen Rechner. Standard: aus.

| Property | Standard | |
|---|---|---|
| `devtools.broker.enabled` | `false` | Broker starten |
| `devtools.broker.bind-address` | `0.0.0.0` | Adresse der Listener |
| `devtools.broker.port` | `1883` | MQTT über TCP, `0` = aus |
| `devtools.broker.tls-port` | `0` | MQTT über TLS, dazu `devtools.broker.tls.keystore`, `.keystore-password`, `.key-password` (JKS/PKCS12) |
| `devtools.broker.websocket-port` | `0` | MQTT über WebSocket (`/mqtt`) |
| `devtools.broker.topic-prefix` | `devtools-mcp` | Präfix aller Topics |
| `devtools.broker.host` | – | Host, den die Apps verwenden sollen; leer = Host der Backend-Adresse |

* **Anmeldung:** Passwort = Token des Benutzers (Sitzungs- oder Desktop-Token, wie für GraphQL), der Benutzername ist
  beliebig. Ohne gültiges Token oder ohne E-Mail im Konto lehnt der Broker ab. Die App holt beim Wiederverbinden das
  aktuelle Token.
* **Rechte** je Benutzer, Adresse = E-Mail des Kontos: nur den eigenen Eingang (`<präfix>/inbox/<e-mail>`) abonnieren,
  die Anwesenheit aller lesen, nur die eigene melden, an jeden Eingang senden – alles andere lehnt der Broker ab.
* **Absender:** Der Broker stempelt jede Nachricht mit der geprüften Adresse (User Property `devtools-sender`, ein
  mitgeschickter Wert wird ersetzt); die App verwirft Angebote und Antworten, deren Absender nicht dazu passt.
* **Ablage:** Sitzungen, für getrennte Apps aufgehobene Nachrichten und Anwesenheit in `broker/` im Datenverzeichnis
  des Backends – sie überstehen Neustarts. Die Listener stehen in `broker/conf/config.xml`, die der Dienst beim Start
  aus den Properties schreibt.
* Die Apps erfahren über die GraphQL-Query `broker` (Host, Ports, Präfix), wie sie ihn erreichen. Für den Broker den
  TLS-Port (oder einen TCP-Proxy mit TLS) verwenden, wenn der Team-Server nicht nur im internen Netz steht.

#### Graph-Storage für die Code-Graphen

Die Code-Graphen des Moduls [Code-Graph](#code-graph) liegen zentral im Backend, in der **Graph-Storage**
(`backend/graph/GraphStorage`) auf Basis von [ArcadeDB](https://github.com/ArcadeData/arcadedb) – wahlweise
**eingebettet** (Standard: Datenbank `graphdb/` im Datenverzeichnis des Backends, im selben Prozess) oder **extern**
(ein ArcadeDB-Server über HTTP). Abfragen laufen als OpenCypher in der Datenbank (native Engine von ArcadeDB).

Das Backend startet die Datenbank **immer beim Hochfahren** (im Hintergrund, der Start wartet nicht darauf); Fehler
stehen im Status und im Log. In der Desktop-App stellt man sie im Reiter **Backend** unter *Graph-Datenbank* ein
(eingebettet oder externer Server mit Host, Port, Datenbank, Benutzer, Passwort – verschlüsselt in `settings.json`);
*Übernehmen* stellt sofort um. Diese Einstellung hat Vorrang vor den Properties; ohne sie gelten die Properties. Mit
Team-Server stellt der Server die Graph-Datenbank ein.

| Property | Standard | |
|---|---|---|
| `devtools.graph.mode` | `embedded` | `embedded` oder `remote` (externer ArcadeDB-Server) |
| `devtools.graph.path` | `<datenverzeichnis>/graphdb` | Verzeichnis der eingebetteten Datenbank |
| `devtools.graph.host` | `localhost` | ArcadeDB-Server (`remote`) |
| `devtools.graph.port` | `2480` | HTTP-Port des Servers |
| `devtools.graph.database` | `devtools` | Datenbank auf dem Server; fehlt sie, wird sie angelegt |
| `devtools.graph.user` | `root` | Benutzer auf dem Server |
| `devtools.graph.password` | – | Passwort |

Externer Server z.B.: `podman run -d --name arcadedb -p 2480:2480 -e JAVA_OPTS="-Darcadedb.server.rootPassword=<passwort>"
arcadedata/arcadedb` und im Backend `devtools.graph.mode=remote`, `devtools.graph.password=<passwort>` (in der
Desktop-App z.B. als `-Ddevtools.graph.mode=remote …` bzw. Umgebungsvariablen `DEVTOOLS_GRAPH_MODE` …).

* **Zugriff der Desktop-App:** über das Interface `GraphProvider` (`shared`). Im **Local-Mode** (eingebettetes
  Backend) verwendet die App die Graph-Storage direkt im selben Prozess. Mit **Team-Server** gehen alle Lese- und
  Schreibzugriffe über die GraphQL-API des Backends (`backend-graphql/v<n>/graph.graphqls`, `GraphQlGraphProvider` in der
  App): `graph(key)` liefert Kopfdaten und die ID der aktuellen Generation, `graphNodes`, `graphEdges`, `graphSearch`,
  `graphShortestPath`, `graphQuery` (lesendes OpenCypher) … lesen damit; gespeichert wird in Portionen
  (`beginGraph` → `writeGraphFiles`/`-Nodes`/`-Edges` → `publishGraph`). `BackendGraphs` entscheidet bei jedem Zugriff.
* **Projekt + Branch statt Pfad:** Ein Graph gehört zum Projekt und zum Git-Branch – Pfad und Rechner spielen keine
  Rolle. Ist das Verzeichnis einem **Backend-Projekt** zugeordnet (Name aus dem `ProjectProvider`, eindeutig als
  `name@eigentümer`), teilen sich alle mit Zugriff auf das Projekt denselben Graphen je Branch (`project:<id>`):
  lesen darf, wer das Projekt sieht, bauen der Eigentümer und Freigaben mit Schreibrecht. Andere Verzeichnisse gelten
  nach Namen im Bereich des Benutzers (`user:<id>|name:<name>`, im Local-Mode `name:<name>`) – auf zwei Rechnern
  derselbe Graph, gleich benannte Ordner verschiedener Benutzer bleiben getrennt. Graphen älterer Versionen (nach Pfad)
  entfernt der erste Start.
* **Gebaut von:** Jeder Graph merkt sich, wer ihn gebaut hat (`builtBy` = Betriebssystem-Benutzer@Rechner). Graphen
  gelöschter Branches entfernt die App nur, wenn sie sie selbst gebaut hat – einen Branch, den jemand anders nur lokal
  hat, kennt das eigene Git nicht. Bauen zwei mit unterschiedlichem Stand desselben Branches, gilt der zuletzt gebaute.
* **Generationen:** Jeder Aufbau schreibt eine neue Generation (`g`) und schaltet `GraphBranch.graphId` am Ende mit
  einem einzigen Kommando um – Leser sehen nie einen halben Graphen. Ersetzte, abgebrochene und gelöschte Generationen
  entfernt ein Aufräumer im Hintergrund (auch Reste nach einem Absturz beim nächsten Start). Jede Schreiboperation ist
  ein einzelnes Kommando (`UNWIND`-Batches à 10.000), eingebettet und extern gleich.
* Aus dem Paket der ArcadeDB-Engine bleiben GraalVM-JavaScript/Truffle weg (Polyglot-Abfragen werden nicht gebraucht).

#### Deployment in WildFly

Alternativ zum Jar läuft der Team-Server als WAR in einem externen WildFly (Jakarta EE 11 / Servlet 6.1, Java 25):
`./gradlew :server:war` baut `devtools-server-<version>-wildfly.war` ohne Jetty. Einstieg ist `WildFlyInitializer`.

* **Pfad:** `jboss-web.xml` deployt unter `/` – wie beim Jar.
  `jboss-deployment-structure.xml` schaltet die WildFly-Subsysteme ab, die Spring selbst mitbringt
  (JPA, CDI/Weld, Faces, JAX-RS, Bean Validation, Logging); `web.xml` mit `metadata-complete` verhindert, dass
  WildFly annotierte Servlets aus den Bibliotheken selbst registriert.
* Getestet mit `quay.io/wildfly/wildfly:41.0.1.Final-jdk25`.
* **Port und Adresse** bestimmt WildFly.
* **Datenverzeichnis:** `~/.devtools-server` des WildFly-Benutzers, oder `-Ddevtools.server.home=…`.
  Admin-Passwort wie oben über `DEVTOOLS_MCP_ADMIN_PASSWORD`.

### Benutzer, Rollen und Rechte

Benutzer, Rollen und Rechte liegen im Backend (Core-Datenbank, Tabellen `app_user`, `app_role`, `role_permission`,
`user_role`) – eingebettet wie auf dem Team-Server. Verwaltet werden sie in der Web-UI (*Benutzer*, *Rollen*) bzw. im
Tab **Benutzer** der Desktop-App, beides mit dem Recht „Benutzer und Rollen verwalten“.

* **Anmeldung beim Start:** Die Desktop-App zeigt vor dem Hauptfenster das Anmeldefenster; ohne Anmeldung sind alle
  Module aus (MCP-Clients sehen keine Tools). *Abmelden* (Tab *Backend*) oder eine abgelaufene bzw. widerrufene
  Anmeldung führen zurück ins Anmeldefenster; beim Benutzerwechsel bekommt der neue Benutzer seine Einstellungen,
  Skripte, Skills und Memories. Ein vom Administrator gesetztes Passwort muss zuerst geändert werden (Desktop-App:
  Anmeldefenster, Web-UI: nur *Mein Konto* erreichbar, API: alles außer `me`, `changePassword`, `logout` → `FORBIDDEN`).
* **Erstes Konto (eingebettet):** Beim ersten Start legt man im Anmeldefenster das Konto des Administrators an. Lief
  die App vorher ohne Anmeldung als `local`, übernimmt die Einrichtung dieses Konto (neuer Name, Passwort, Rolle
  Administrator) – Profile, Einstellungen, Projekte, Skills und Memories bleiben (Marker `account-setup.done`).
* **Ohne Fenster** (`--headless`): Anmeldung über `DEVTOOLS_MCP_TOKEN` (persönliches Desktop-Token) oder
  `DEVTOOLS_MCP_USER` + `DEVTOOLS_MCP_PASSWORD`; ein früher in `settings.json` eingetragenes Desktop-Token gilt
  weiter. Ohne Konto im eingebetteten Backend legt die erste Anmeldung über Benutzer + Passwort den Administrator an.
  Fehlt die Anmeldung, läuft der MCP-Server ohne Tools.
* **Rollen:** Ein Benutzer hat beliebig viele Rollen, ihre Rechte addieren sich. Eingebaut ist **Administrator** (alle
  Rechte, nicht änderbar, nicht löschbar); vorbelegt **Benutzer** (alle Module, eigene Einstellungen, Projekte anlegen,
  Desktop-Tokens), frei änderbar. Weitere Rollen lassen sich anlegen, kopieren und löschen.
* **Systemrechte:**

  | Recht | Schlüssel | erlaubt |
  |---|---|---|
  | Benutzer und Rollen verwalten | `users.manage` | Benutzer anlegen, sperren, löschen, Passwörter setzen; Rollen festlegen |
  | Globale Einstellungen | `settings.global` | Vorgaben für alle setzen, Felder sperren |
  | Eigene Einstellungen | `settings.own` | Überschreibungen für sich und in Profilen, Profile anlegen/ändern/löschen |
  | Projekte anlegen | `projects.create` | eigene Projekte anlegen, ändern, freigeben |
  | Alle Projekte verwalten | `projects.manage-all` | Projekte anderer ändern, freigeben, löschen |
  | Vorlagen veröffentlichen | `templates.publish` | Skills und Skripte als globale Vorlage veröffentlichen/zurückziehen |
  | Mit allen teilen | `shares.all` | eigene Skills und Memories für alle Benutzer freigeben (vorbelegt in der Rolle Benutzer) |
  | Desktop-Tokens erzeugen | `tokens.create` | persönliche Tokens für den Start ohne Anmeldedialog |

* **Module und Tools:** `module:*` (alle Module und Tools, auch künftige aus Plugins und Skripten), `module:<id>` (ein
  Modul mit allen Tools, z.B. `module:git`) oder `tool:<name>` (ein einzelnes Tool, z.B. `tool:git_status`). Module
  ohne Tools (Grundeinstellungen, Freigaben) brauchen kein Recht; die Module der Skripte deckt auch `module:scripts`
  ab. Nicht erlaubte Tools registriert die Desktop-App gar nicht, ihr Modul steht als „keine Berechtigung“ in der
  Liste. Die Tools laufen auf dem Rechner des Entwicklers – durchgesetzt werden diese Rechte deshalb in der App;
  schreibende Skill-, Memory- und Skript-Operationen (`skills_create`, `memories_save`, `scripts_save` …) prüft
  zusätzlich das Backend.
* **Sofort wirksam:** Geänderte Rollen und Rechte kommen per Subscription in den Desktop-Apps an (Tools werden neu
  aufgebaut), die Web-UI liest Rechte und Status bei jeder Anfrage neu. Es bleibt immer mindestens ein aktiver Benutzer
  mit „Benutzer und Rollen verwalten“ – Sperren, Löschen oder Rechteentzug des letzten wird abgelehnt.
* **Passwörter raten:** Nach 5 Fehlversuchen für einen Benutzernamen ist er 30 s gesperrt, danach jeweils doppelt so
  lange (höchstens 15 min) – für Desktop-Apps und Web-UI gemeinsam.

### Profile und Einstellungs-Ebenen

Die wirksamen Modul-Einstellungen sind die Vorbelegung des Moduls, darüber die Ebenen **Global → Benutzer → Profil**;
jede Ebene speichert nur, was sie vorgibt bzw. überschreibt. Speichern in der Desktop-App schreibt ins aktive Profil
(nur geänderte Werte).

* **Global:** Vorgaben für alle (Recht „Globale Einstellungen“; Web → *Globale Einstellungen*; je Feld „vorgeben“).
* **Benutzer** („Alle meine Profile“) und **Profil** (z.B. Work, Home) überschreiben einzelne Felder, Modul an/aus
  und einzelne Tools (*Einstellungen*: je Feld „überschreiben“, sonst geerbt mit Herkunft). Geheimnisse liegen
  verschlüsselt (`secret.key`) in der Core-Datenbank (`module_override`).
* **Aktives Profil** wird oben in der Web-UI oder im Tab *Backend* der Desktop-App umgeschaltet (Verwaltung in der
  Web-UI unter *Profile*: anlegen, kopieren samt Überschreibungen, umbenennen, löschen – das letzte bleibt). Jeder
  Benutzer startet mit „Standard“. Die Desktop-Apps übernehmen den Wechsel sofort (gleiche MCP-Session, neue Tools).
* **Sperren:** Mit dem Recht „Globale Einstellungen“ sperrt man unter *Globale Einstellungen* einzelne Felder,
  „Modul an/aus“ oder alle Tool-Schalter eines Moduls. Gesperrtes gilt nur global; Überschreibungen werden beim Speichern abgelehnt und beim
  Auflösen ignoriert (auch bestehende).
* Die Formulare der Web-UI entstehen aus den Modulen, die die Desktop-Apps melden (Tabelle `module_catalog`) – auch
  aus Plugins. Solange sich keine App verbunden hat, zeigt die Web-UI keine Module. Aufgebaut sind sie wie in der
  Desktop-App: Modulliste mit Filter, Pflichtfelder mit Stern, Tools mit Beschreibung, und die Felder von
  Provider-Gruppen (Jira, GitHub …) je Gruppe auf einem Reiter statt untereinander. Die Gruppe geht nicht mit dem
  Katalog an den Server; die Web-UI erkennt sie am Muster `<gruppe>.enabled` / „<Gruppe>: aktiv“ aus `ConfigGroup`.
  *Verbindung testen* und Modul-Aktionen gibt es nur in der Desktop-App – der Server führt keine Module aus.

### Projekte und Freigaben

* Ein **Projekt** ist im Backend nur Metadaten: Eigentümer, Name, optional Beschreibung, Sonar-Projektschlüssel und
  Ticket-Projekt (Web-UI → *Projekte* bzw. Tab *Backend* → *Neues Projekt*; Core-DB `project`, `project_share`).
* Das **Verzeichnis** ordnet jeder in seiner Desktop-App zu (Tab *Backend* → *Verzeichnis wählen…*). Projekte mit
  Verzeichnis ergänzen die Verzeichnis-Felder von **Git** (`repositories`), **Build** und **Code-Graph**
  (`projects`); eigene heißen in den Tools wie angelegt, freigegebene `name@eigentümer`.
* **Freigaben** vergibt der Eigentümer (oder wer „Alle Projekte verwalten“ darf) je Benutzer: *nur lesen* oder
  *lesen + schreiben*. Nur lesend lehnen `git_create_branch`/`checkout`/`stage`/`unstage`/`commit`, `build_run`/`build_test` (führen Code
  des Projekts aus) und ein nötiger Neuaufbau des Code-Graphen ab (`Workspaces.requireWritable`, Prüfung bei jedem
  Aufruf).
* `projects_list` zeigt dem LLM die Projekte mit Zugriff, lokalem Verzeichnis, erkanntem Git/Gradle/Maven,
  Sonar-Schlüssel und Ticket-Projekt.

### Syntaxbäume für viele Sprachen (reines Java)

`SyntaxEngine` liefert für eine Datei den Syntaxbaum (AST) – für Java, Kotlin, Scala, Python, JavaScript, TypeScript,
TSX, Go, Rust, C, C++, C#, PHP, Ruby und Bash. Knotentypen und Feldnamen sind die der jeweiligen tree-sitter-Grammatik
(`node-types.json` im Grammatik-Repository); der Baum ist eine reine Java-Struktur, beliebig lange haltbar und von
mehreren Threads lesbar.

```java
SyntaxTree tree = SyntaxEngine.parse(Language.forFile(path).orElseThrow(), Files.readString(path));
for (SyntaxNode fn : tree.root().findByType("function_definition", "method_declaration")) {
    System.out.println(fn.child("name").text() + " Zeile " + fn.line());
}
tree.walk(n -> !n.type().equals("class_body"));   // Vorordnung, false = Kinder überspringen
tree.root().toSExpression(3);                     // (program (class_declaration name: (identifier) …))
```

* **Enthalten:** benannte Knoten und Schlüsselwörter (`public`, `static`, `async`, `def` …) als unbenannte Kinder;
  fehlende Tokens der Fehlerkorrektur immer, sonstige Satzzeichen und Operatoren nur mit
  `parse(language, source, true)`. Offsets in UTF-8-Bytes, Zeilen/Spalten 0-basiert
  (`line()`/`endLine()` 1-basiert). Syntaxfehler: `hasError()`, `isError()`, `isMissing()` – der Baum ist trotzdem
  vollständig.
* **Wie:** tree-sitter (Kern 0.26.6) samt Grammatik ist je Sprache ein eigenständiges WebAssembly-Modul unter
  `src/main/resources/tree-sitter/`. [Chicory](https://github.com/dylibso/chicory) übersetzt es beim ersten Gebrauch
  der Sprache in JVM-Bytecode (~0,3 s für Java) und führt es aus – zur Laufzeit wird nichts Natives geladen. Je Datei
  ein Aufruf ins Modul: die Brücke `natives/tree-sitter-wasm/ast.c` legt den Baum flach in einen Puffer, Java liest ihn
  am Stück. Wasm-Instanzen sind nicht threadsicher; jeder Aufruf leiht sich eine aus einem Pool je Sprache.
* **Neu bauen:** `WASI_SDK=/opt/wasi-sdk sh natives/build-tree-sitter-wasm.sh [sprache …]` (wasi-sdk, Java, curl;
  Versionen der Grammatiken im Skript). Unter Windows blockiert Smart App Control das `wasm-ld.exe` von wasi-sdk –
  dann übernimmt YoWASP (Clang/LLD selbst als WebAssembly in Node), siehe Kopf des Skripts.
* **Geschwindigkeit:** HotSpot übersetzt Methoden über 8000 Bytes Bytecode nie per JIT. Der generierte Lexer jeder
  Grammatik ist ein einziger riesiger `switch` – `natives/tree-sitter-wasm/SplitLexer.java` zerlegt ihn beim Bauen in
  kleine Funktionen, der Kern wird ohne großflächiges Inlining übersetzt (`-fno-inline-functions`). Gemessen an den
  337 Java-Dateien dieses Projekts (3,3 MB, ein Thread): ~0,7 MB/s, die frühere native Anbindung schaffte ~3,9 MB/s;
  ohne die Zerlegung waren es 0,16 MB/s.

### Code-Graph

Angelehnt an den AST-Durchlauf von [graphify](https://github.com/safishamsi/graphify), aber in Java und ohne LLM:
tree-sitter liest alle Quelldateien eines freigegebenen Projekts in zwei Durchläufen – erst Deklarationen, dann
Referenzen, aufgelöst über die Deklarationen aller Dateien. Java mit Typauflösung (`JavaExtractor`), alle übrigen
Sprachen der [Syntaxbäume](#syntaxbäume-für-viele-sprachen-reines-java) – Kotlin, Scala, Python, JavaScript/TypeScript,
Go, Rust, C/C++, C#, PHP, Ruby, Bash – über Namen (`SourceExtractor`); alle anderen Dateien als Dateiknoten. Gemessen an eGECKO (~10.800 Dateien, noch mit der
früheren nativen Anbindung): Aufbau ~20 s, Datei ~115 MB, ~280 MB Heap für den geladenen Graphen, Abfragen im
Millisekundenbereich, Prüfung „aktuell?“ ~1,5 s. Das Parsen ist seit der Umstellung auf reines Java (siehe
[Syntaxbäume](#syntaxbäume-für-viele-sprachen-reines-java)) etwa 5× langsamer, der Aufbau entsprechend länger.

* **Syntaxbäume:** über `SyntaxEngine` (Paket `systems.grebe.devtools.mcp.syntax`) – tree-sitter als WebAssembly in
  Chicory, keine nativen Bibliotheken. Früher FFM/jtreesitter mit aus dem Temp-Verzeichnis entpackten
  DLL/.so-Dateien; Windows blockiert solche unsignierten Bibliotheken (Smart App Control, WDAC, AppLocker).

* **Knoten:** `package`, `file`, `class`/`interface`/`enum`/`record`/`annotation`, `method`, `constructor`, `field`
  (mit Datei, Zeilen, Modifiern, Signatur, erstem Javadoc-Satz) sowie `external` für referenzierte Bibliothekstypen.
  IDs: `com.acme.OrderService`, `com.acme.OrderService#save(Order)`, `…#<init>(Repo)`, `…#repo`, `file:src/…`.
  Andere Sprachen: Typen mit Paket/Namespace (Kotlin, Scala, C#, PHP, C++), sonst mit dem Modul der Datei
  (`web/src/user.service.ts` → `web.src.user_service.UserService`; Go: Verzeichnis = Paket); Funktionen außerhalb von
  Typen gehören dem Modul (`web.src.user_service#helper(string)`), in Kotlin der Datei-Fassade wie in der JVM
  (`com.acme.UtilsKt#hello(String)`) – Java-Aufrufe in Kotlin-Code werden so aufgelöst. Parameter in den IDs: Typ,
  wo die Sprache ihn nennt, sonst der Name; Konstruktoren (`__init__`, `constructor`, `__construct`, `initialize`) als
  `<init>`. Sehr große oder minifizierte Dateien (über 1 MB bzw. im Schnitt über 300 Zeichen je Zeile) bleiben
  Dateiknoten.
* **Kanten:** `contains`, `imports`, `extends`, `implements`, `overrides`, `calls`, `instantiates`, `has_type`
  (Feld-/Rückgabetyp innerhalb des Projekts), `annotated_with`. Jede Kante trägt die Sicherheit wie bei graphify:
  `EXTRACTED` (steht so im Code, z.B. Aufruf über ein Feld mit deklariertem Typ), `INFERRED` mit Score (abgeleitet,
  z.B. über den Rückgabetyp einer Aufrufkette 0.8, über den Methodennamen bei unbekanntem Empfänger 0.6,
  `overrides` ohne `@Override` 0.9), `AMBIGUOUS` (mehrere Kandidaten – Kante zu jedem). Überladungen gleicher
  Stelligkeit werden über die Argumenttypen eingegrenzt (Literale, Variablen, Felder, Rückgabetypen; passt ein bekannter
  Typ sicher nicht, fällt die Überladung weg) und sind nur dann noch `AMBIGUOUS`, wenn die Argumente es offenlassen.
  Andere Sprachen: Aufrufe im eigenen Typ (`self`/`this`, in Kotlin/Scala/C#/C++/Ruby auch ohne), in derselben Datei
  bzw. demselben Modul und über den Typnamen sind `EXTRACTED`; `modul.funktion()` (Go-Pakete, Python-Module) 0.9,
  Typen über den Namen projektweit 0.8, Funktionen 0.7, Methoden unbekannter Empfänger 0.6 – bei mehr als drei
  Kandidaten keine Kante. `imports` verbinden Dateien (JS/TS relativ, Python, C-Includes) bzw. Typen (Kotlin, Scala, PHP).
  Mehrfache Fundstellen werden zu einer Kante mit `count` zusammengefasst. **Aufrufe über Interfaces und
  Oberklassen:** Ruft Code eine Methode auf, die überschrieben wird, kommt je Implementierung (auch über mehrere
  Stufen) eine Kante `calls` dazu – `INFERRED`, Score 0.7 –, damit Aufrufketten und `graph_path` bis in die
  Implementierungen führen; bei mehr als 12 Implementierungen unterbleibt das (Rauschen). Gemessen an diesem
  Repository: rund 1.700 solcher Kanten bei gut 50.000.
* **Grenzen:** keine vollständige Typinferenz (Lambdas, Generics-Rückgaben, `var` aus externen Aufrufen). Der
  gespeicherte Graph kennt außerhalb des Projekts nur die Namen der JDK-Typen (Stern-Imports wie `java.util.*`,
  `java.lang` vollständig) – Aufrufe auf Bibliothekstypen erzeugen dort keine Kante; dafür gibt es die dynamischen
  Graphen. Andere Sprachen ohne Typinferenz (Auflösung über Namen); Aufrufer einer Zeile mit mehreren Funktionen
  (Einzeiler) werden der kleinsten zugeordnet.
* **Dynamische Graphen (`graph_dynamic`):** temporär, nur im Speicher der App (`DynamicGraphs`), nie gespeichert;
  ID `dyn:<n>`, die alle Abfrage-Tools statt eines Projekts annehmen. Verfällt nach `ttlMinutes` ohne Nutzung
  (Standard 30), höchstens fünf gleichzeitig, `drop` entfernt einen. Genauer, weil Bibliotheken mitgelesen werden:
  * **Projekt mit Klassenpfad:** der `JavaResolver` kennt JDK und Bibliotheks-JARs (`Libraries`, gelesen mit
    `java.lang.classfile`): Aufrufe in Bibliotheken (`RestTemplate#exchange`), Ketten über Bibliotheks-Rückgabetypen,
    Überschreibungen von Bibliotheksmethoden, Obertypen außerhalb des Projekts – und Aufrufe über Interfaces bzw.
    Template-Methoden einer Bibliothek bis in die eigenen Implementierungen.
  * **Bibliotheken aus dem Bytecode:** `libraries` (Paket, Klasse, `*`-Muster oder JAR-Pfad) holt die Klassen mit
    allen nicht-privaten Membern hinein; ihre Kanten (`calls`, `instantiates`, Methodenreferenzen) stammen aus dem
    Bytecode und sind exakt, Lambdas und anonyme Klassen zählen zur umschließenden Methode. Auch ohne Projekt, z.B. um
    eine Bibliothek zu erkunden. Höchstens 4.000 Klassen je Graph.
  * **Welche JARs:** zuerst `jars` und JARs im Projekt (`lib/`, `WEB-INF/lib` …), dann die Suchpfade (Maven-Repository,
    Gradle-Cache) – dort nur Gruppen, deren Name mit den ersten zwei Paketsegmenten beginnt. Mehrere Versionen: eine in
    den Build-Dateien des Projekts genannte gewinnt, sonst die höchste. Ohne `libraries` bleiben alle vom Projekt
    verwendeten Bibliotheken außer dem JDK im Graphen, mit `libraries` nur die passenden; das JDK hilft beim Auflösen
    immer mit.
* **Communities:** Louvain über die auf Typen hochgezogenen Kanten, deterministisch (graphify verwendet Leiden).
  Member erben die Community ihres Typs.
* **Je Projekt und Branch:** Gebaut wird immer der im Arbeitsverzeichnis ausgecheckte Git-Branch (JGit); gespeichert
  wird unter Projekt + Branch (Datenbank: siehe Graph-Storage, Datei: im Projektverzeichnis), ohne Git genau ein Graph. Alle Abfrage-Tools nehmen optional `branch` und lesen
  dann einen anderen gespeicherten Branch (`graph_branches` listet sie); ohne Angabe gilt der ausgecheckte. Nach
  jedem Aufbau werden Graphen von Branches gelöscht, die es weder lokal noch auf einem Remote mehr gibt (in der
  Datenbank nur die auf diesem Rechner gebauten).
* **Ablage Datenbank (Standard, `storage=database`):** die [Graph-Storage des Backends](#graph-storage-für-die-code-graphen)
  (ArcadeDB, eingebettet oder extern) – im Local-Mode direkt, mit Team-Server über GraphQL. Datenmodell mit
  Typ-Vererbung statt mehrerer Labels: `Class`, `Interface`, `Enum`, `Record`, `Annotation` erben von `Type`,
  `Constructor`, `Method`, `Field` von `Member`, alle (auch `Package`, `File`, `External`) von `CodeNode {g, uid, id,
  kind, name, file, line, …, community, t}` – `MATCH (n:Type)` findet alle Typen; echte Kantentypen `CALLS`,
  `EXTENDS`, … mit `{conf, score, count, line}`, dazu `SourceFile {g, path, sha256, …}` für die Änderungserkennung
  und `GraphBranch {branchKey, root, branch, commitId, graphId, pendingGraphId, stats, communities, …}` als Anker.
  `g` ist die `graphId` des Branches (siehe Generationen in der Graph-Storage); eindeutiger Index auf `uid = g|id`
  für den Knoten-Lookup beim Kantenimport. Alle Abfragen laufen als OpenCypher in der Datenbank
  (`ArcadeGraphReader`), der Graph wird nie komplett geladen. Gemessen an diesem Repository (590 Dateien, 15.800
  Knoten, 48.500 Kanten, eingebettet): Aufbau 4,4 s, Prüfung „aktuell?“ 0,6 s, Abfragen 0,1–1 s; das Entfernen der
  alten Generation (≈ 4,5 s) läuft danach im Hintergrund. Ältere Einstellungen `storage=neo4j` gelten als
  `database`.
* **Ablage Datei** (`storage=file`): `devtools-fileinfo@<branch>.graph` (ohne Git `devtools-fileinfo.graph`) im
  Projektwurzelverzeichnis: JSON mit `stats`, `communities`, `files` (Pfad, SHA-256, Zeilen, Syntaxfehler), `nodes`,
  `edges` – ein Eintrag je Zeile, damit Diffs lesbar bleiben. Kompakt: Kanten sind Arrays
  `[von, nach, relation, sicherheit?, score?, anzahl?, zeile?]` mit Indizes in `nodes`, Standardwerte (`EXTRACTED`,
  Datei eines Members = Datei seines Typs) entfallen. Wird atomar geschrieben; ein anderes Format (`version`) führt
  zum Neubau. Abfragen laufen auf dem geladenen Graphen (höchstens zwei im Speicher). Soll die Datei nicht ins
  Repository, `devtools-fileinfo*.graph` in `.gitignore` aufnehmen.
* **Aktualität:** `graph_build` baut nur neu, wenn sich eine Quelldatei geändert hat (SHA-256) oder Dateien
  hinzugekommen/entfallen sind; die Prüfsumme einer Datei mit unveränderter Größe und Änderungszeit wird aus dem
  Zwischenstand übernommen statt neu gelesen (`force` liest alles); die Abfrage-Tools bauen, falls der Graph des ausgecheckten Branches fehlt, und
  suchen dann – ein Hinweis vor der Antwort meldet den Aufbau.
* **Automatisch und inkrementell:** Bei jedem Commit (egal ob aus DevTools, IDE oder Shell), Branch-Wechsel und
  neuen Branch aktualisiert die App den Graphen des Projekts im Hintergrund (`GraphAutoIndexer`, prüft alle 5 s
  HEAD und lokale Branches; `devtools.graph.watch-interval`; Einstellung *Automatisch indizieren*, nur bei
  eingeschaltetem Modul). Graphen und Zwischenstände bleiben bewusst nicht im Speicher der App (große Projekte
  belegten sonst mehrere GB); die eingebettete ArcadeDB hält höchstens 128 MB Seiten im Speicher
  (`-Darcadedb.maxPageRAM=<MB>` ändert das).
  * **Lesen:** Ändert sich eine Datei, werden alle Dateien gelesen.
  * **Speichern:** nur der Unterschied zum gespeicherten Stand (`GraphDelta`: Dateien, Knoten, Kanten hinzu/geändert/
    entfernt) in einer Transaktion, in place. Den alten Stand liest die App dafür seitenweise aus der Datenbank
    (`GraphReader.nodesAfter`, 5.000 Knoten samt ausgehender Kanten je Seite) und gleicht ihn sortiert ab – auch
    nach einem Neustart. Komplett geschrieben wird mit *Komplett neu*, wenn sich mehr als ein Viertel des Graphen
    ändert, bei einer mit anderen Branches geteilten Generation, in der Datei-Ablage und mit Team-Server (dessen
    GraphQL-API kann noch nicht seitenweise lesen).
  * **Neuer Branch:** Hat ein anderer Branch genau diesen Stand gespeichert, zeigt der neue auf dieselbe Generation
    (`link`) – nichts wird gebaut. Ein neuer, nicht ausgecheckter Branch auf dem ausgecheckten Commit übernimmt so den
    Graphen, wenn das Arbeitsverzeichnis keine Java-Änderungen hat. Geteilte Generationen werden nie in place
    geändert; der erste eigene Aufbau schreibt eine eigene.
  * Gemessen an diesem Repository (602 Dateien, eingebettet), vor dem Umbau auf seitenweises Lesen: erster Aufbau
    12 s, ohne Änderung 0,07 s.
* **Abfragen:** `graph_report` (God Nodes, meistaufgerufene Methoden, Communities, überraschende Verbindungen zwischen
  Paketen), `graph_find` (Name, `*`-Platzhalter), `graph_files` (Dateien nach Name, Stichworten, `*`-Muster oder
  Pfad – oder mit `related` über Kanten, z.B. alle Dateien, die einen Typ verwenden – je Datei Länge und passende
  Typen/Member mit Zeilenbereich bzw. Begründung), `graph_read` (Quelltext gezielt: Methode inkl. aller Überladungen,
  Typ, Datei oder `lines='von-bis'`; Typen/Dateien über 150 Zeilen als Gliederung mit Signaturen und Zeilenbereichen;
  liest das Arbeitsverzeichnis und warnt, wenn die Datei seit `graph_build` geändert wurde), `graph_explain` (alles zu einem Knoten), `graph_neighbors`
  (Aufrufbaum, `direction=in` = wer ruft mich), `graph_path` (kürzester Weg, ohne Abkürzung über externe Typen;
  Datenbank: `allShortestPaths`), `graph_query` (Frage → Stichworte inkl. CamelCase und einfacher Wortstämme wie *gebucht* ~
  `buchen` → beste Treffer, Testcode nachrangig → verbindender Teilgraph), `graph_branches` (gespeicherte Branches),
  `graph_cypher` (freies, nur lesendes OpenCypher – schreibende Klauseln lehnt die Datenbank in Abfragen ab, `$g` ist
  auf Projekt+Branch gesetzt und Pflicht). Beide Ablagen liefern dieselben Antworten (`DatabaseGraphStorageTest`
  vergleicht die Ausgaben direkt, `GraphQlGraphProviderTest` über die GraphQL-API).
* **Graph zuerst:** Die Server-Instructions des Moduls weisen das LLM an, in freigegebenen Java-Projekten Dateien
  **immer zuerst** über `graph_files`, `graph_query` oder `graph_find` zu suchen und mit `graph_read` nur die nötigen
  Stellen zu lesen – `grep`, `find`, Glob oder ganze Dateien erst, wenn der Graph nichts liefert (Nicht-Java-Dateien,
  Konfiguration, Texte in Strings/Kommentaren). Suchbegriffe behalten Umlaute (*veröffentlicht* bleibt ein Wort).
* **Einstellungen:** Projekte/Sammelordner, Standardprojekt, Ablage (`database`/`file`), Ausschlüsse (Ordnername
  außerhalb von `src/`, relativer Pfad oder `*.endung`), Tests einbeziehen, max. Dateien, Bibliotheken (Suchpfade
  für `graph_dynamic`, Standard Maven-Repository und Gradle-Cache), automatisch indizieren.
  Eingebettete oder externe ArcadeDB stellt das Backend ein (`devtools.graph.*`). *Verbindung testen* prüft die
  Graph-Storage (mit Version) und listet die gespeicherten Branches.
* **Indizieren in der App:** Im Modul unter **Aktionen** ein Projekt wählen und *Indizieren* klicken (optional
  *Komplett neu*) – mit Fortschrittsbalken, Abbrechen und dem Stand der vorhandenen Graph-Datei. Läuft mit der
  gespeicherten Konfiguration und auch bei inaktivem Modul, d.h. ohne dass `graph_*`-Tools beim LLM erscheinen.
  Andere Module können eigene Aktionen über `ToolModule#actions()` (`core/ModuleAction`) anbieten.

### Skills – prozedurales Gedächtnis des LLM

Ein Skill registriert einen wiederkehrenden Aufgabentyp mit seinem erprobten Ablauf, z.B. `ticket-review`: wie ein
Ticket geprüft wird (Schritte, Kriterien, Tool-Aufrufe, Vorlieben des Nutzers). Was bei einem einzelnen Durchlauf
konkret passiert ist, gehört nicht in den Skill, sondern in eine [Memory](#memories--gedächtnis-für-frühere-aktionen).

Angelehnt an das Skill-Management von Hermes: Das LLM sucht vor einer Aufgabe mit `skills_list` passende Skills und
lädt sie mit `skills_view`. Nach einer schwierigen, mehrstufigen oder korrigierten Aufgabe legt es selbst einen Skill
an (`skills_create`) oder verbessert einen bestehenden gezielt (`skills_patch`, `old_string` → `new_string`, muss
eindeutig sein). Wann das passieren soll, steht in den Server-Instructions und in den Tool-Beschreibungen.

* **Aufbau** wie ein `SKILL.md`: Name (`a-z0-9._-`), ein Satz `description` („wann greift der Skill“), Kategorie,
  Tags, Markdown-Inhalt, dazu Zusatzdateien unter `references/`, `templates/`, `scripts/`, `assets/`.
* **Zusatzdateien beliebigen Inhalts:** `skills_write_file` nimmt genau eines von `file_content` (Text),
  `content_base64` (kleine Binärdateien) oder `source_path` (lokale Datei, beliebig groß). Text bis „Max. Zeichen je
  Inhalt“ bleibt im Skill und mit `skills_patch` änderbar; alles andere (Bilder, PDFs, Office, Archive, große Texte)
  wird ohne Größengrenze als **Anhang** in der [Dateiablage](#dateiablage-für-anhänge) gespeichert und lässt sich nur
  ersetzen. `skills_view` mit `file_path` zeigt Text direkt und speichert Binäres als lokale Datei (ohne
  `target_path` unter `attachments/` im Datenordner der App), deren Pfad das LLM mit eigenen Werkzeugen öffnen kann.
  `source_path` und `target_path` müssen in „Dateien anhängen aus und speichern in“ (Modul Skills) oder in den
  globalen „Freigaben“ liegen – außer die Beschränkung ist dort aufgehoben.
* **Registrierung (`triggers`):** Tool-Namen oder Präfixe (`ticket_get`, `pr_*`), für die der Skill gilt. Ruft das LLM
  ein solches Tool auf, hängt der Server einmal je Session eine Zeile an das Ergebnis: „[DevTools] Registrierter Skill
  für ticket_get: ticket-review – … (per skills_view ladbar)“. Ein bereits geladener Skill wird nicht mehr genannt.
* **Sparsam ausgeliefert:** `skills_list` zeigt je Skill nur Name und gekürzte Beschreibung (ohne Tags); bei Suchtext
  und genau einem Treffer kommt der Inhalt gleich mit (spart den zweiten Aufruf). `skills_view` hat statt Frontmatter
  eine Kopfzeile (Name, Revision, Herkunft, Registrierung).
* **Historie:** jede Änderung erzeugt eine Revision mit Aktion und Notiz (`skills_history`). Mit
  `expected_revision` lehnt ein Patch ab, wenn der Skill inzwischen woanders geändert wurde.
* **Ablage im Backend:** Skills liegen im Backend (eingebettet oder Team-Server) und gehören der E-Mail des
  Benutzerkontos; globale Vorlagen verwaltet, wer das Recht „Vorlagen veröffentlichen“ hat. Die App erreicht sie
  über GraphQL, Änderungen meldet `skillsChanged` (die Skills-Ansicht aktualisiert sich live).
* **Persistenz:** Spring Data JPA (`SkillRepository`, `SkillRevisionRepository`; Zusatzdateien hängen per Cascade am
  Skill) auf Hibernate ORM 7 und HikariCP, Transaktionen per `@Transactional` im `SkillService`. Standard ist die
  H2-Datei `skills.mv.db` im Datenordner; andere Datenbank über `devtools.skills.datasource.url/username/password`
  (eine bisher gemeinsam genutzte Skill-Datenbank lässt sich direkt übernehmen; früher im Skill-Modul eingetragene
  Verbindungen übernimmt die Desktop-App beim Start). Schema per `hibernate.hbm2ddl.auto=update`
  (`devtools.skills.schema-action`). Ist die Datenbank nicht erreichbar, startet das Backend nicht.
* **Selbstverbesserung** (angelehnt an Hermes' Skill-Review):
  * `skills_review` liefert eine Review-Checkliste (Signale, Reihenfolge *geladenen Skill patchen → übergreifenden
    erweitern → Zusatzdatei → neu anlegen*, was nicht festzuhalten ist), die in dieser Client-Session geladenen und
    geänderten Skills und die vorhandene Bibliothek.
  * **Erinnerung:** Nach *N* Tool-Aufrufen (Einstellung „Review-Erinnerung“, Standard 5, 0 = aus) ohne
    Skill-Pflege hängt der Server an das Tool-Ergebnis einen Hinweis auf `skills_patch`/`skills_create`/
    `skills_review`. Gezählt wird je MCP-Session über alle Module; `skills_create/patch/update/…/review` setzen
    zurück. Ein MCP-Server kann das Modell nicht selbst anstoßen – Tool-Ergebnisse sind der einzige Kanal, der bei
    jedem Client ankommt.
  * **Bibliothekshinweis:** Der erste Aufruf einer Session – und der erste nach 30 min Pause – bekommt einen
    Hinweis auf die Skill-Bibliothek (Anzahl bzw. „noch leer“), außer er ist selbst ein `skills_*`-Aufruf.
    Grund: Hermes übernimmt die Server-Instructions nicht und zeigt ausgelagerte Tools nur mit dem ersten Satz;
    eine Session nutzt oft nur ein, zwei DevTools-Tools, sodass die N-Aufrufe-Erinnerung nie fällig würde.
  * Beide Hinweise sind **Zustandsbeschreibungen, keine Befehle**: Hermes verpackt MCP-Ergebnisse in
    `<untrusted_tool_result>` und weist das Modell an, darin enthaltene Aufforderungen zu ignorieren.
  * Der **erste Satz** jeder Skill-Tool-Beschreibung (≤ 60 Zeichen) nennt den Auslöser – nur er erscheint im
    Tool-Katalog von Hermes.
  * **MCP-Prompt** `skills_review` (Argument `focus`) für den manuellen Anstoß, z.B. als Slash-Befehl.
  * Review, Prompt und Erinnerung gibt es nur, wenn „Anlegen und Bearbeiten“ an ist.
* **Als MCP-Skills ([Skills-Extension](https://modelcontextprotocol.io/extensions/skills/overview),
  `io.modelcontextprotocol/skills`):** Jeder sichtbare Skill ist ein Agent Skill unter `skill://<name>/SKILL.md`
  (Frontmatter `name`, `description` + Inhalt), Zusatzdateien unter `skill://<name>/<pfad>` – gelistet in
  `resources/list` und lesbar per `resources/read`, also auch in Clients ohne die Extension (z.B. als @-Erwähnung in
  Claude Code). Dazu `skills/list` und `skills/get` mit Manifest (SHA-256 und Größe je Datei) und die Extension in
  den Capabilities des `initialize`. Angeboten, solange `skills_view` aktiv ist. Das Java-SDK (2.2) kennt
  `capabilities.extensions`, aber keine Skills-Methoden; die sind deshalb nachgerüstet (`SkillResources`) und nach
  einem SDK-Update zu prüfen.
  * **Mit Hermes:** Hermes hat einen eigenen Hintergrund-Review, der in `~/.hermes/skills` schreibt. Sollen die
    Skills nur hier liegen, dort `skills.creation_nudge_interval: 0` setzen – sonst entstehen zwei Bibliotheken.
    Hermes' System-Prompt verweist trotzdem auf sein eigenes `skill_manage`; damit das Modell die `skills_*`-Tools
    wählt, braucht es zusätzlich einen Hinweis auf Hermes-Seite (z.B. einen Hermes-Skill oder Memory-Eintrag
    „dauerhaftes Wissen über devtools-Tools/-Projekte → `skills_*`“).
* **Mehrere Benutzer (User-Scoping):** Jeder Skill gehört einem Benutzer, erkannt an der Git-E-Mail
  (`git config --global user.email`) oder der „Benutzer-E-Mail“ im Modul. Auf einer gemeinsamen Datenbank sieht und
  ändert jeder nur seine eigenen Skills; gleiche Namen bei verschiedenen Benutzern sind erlaubt. Die Historie hält fest,
  wer geändert hat.
* **Globale Vorlagen:** schreibgeschützte Skills für alle Benutzer, in `skills_list` mit „(global)“ markiert.
  Ändert das LLM eine Vorlage (`skills_patch`, `skills_update`, `skills_write_file`, `skills_remove_file`), entsteht in
  derselben Transaktion eine persönliche Kopie samt Zusatzdateien, auf die die Änderung wirkt; sie verdeckt ab dann die
  Vorlage. Schlägt die Änderung fehl, bleibt auch keine Kopie zurück. Löschen der Kopie zeigt wieder die Vorlage;
  Vorlagen selbst sind nicht löschbar.
  * Veröffentlichen/Aktualisieren und Zurückziehen nur in der App (Tab **Skills**) mit dem Schalter „Globale Vorlagen
    verwalten“. Der Schalter ist Komfort, kein Zugriffsschutz – wer Vorlagen wirklich absichern will, vergibt die
    Schreibrechte in der Datenbank entsprechend.
  * Wurde eine Vorlage nach dem Kopieren weiterentwickelt, zeigt die Übersicht die Kopie als „Kopie ⟳“ mit beiden
    Revisionen.
* **Bestehende Datenbanken** (vor dem User-Scoping) werden beim Start einmalig angehoben: Spalte `owner` ergänzen, alle
  vorhandenen Skills dem aktuellen Benutzer zuordnen, alte Regel „Name global eindeutig“ entfernen. Nur mit Schema
  `update`; ohne bekannten Benutzer bleibt die Datenbank unangetastet und das Modul meldet den Fehler.
* **Übersicht in der App:** Tab **Skills** – links alle Skills (Name, Kategorie, Revision, wie oft geladen, zuletzt
  geändert) mit Suche über Name/Beschreibung/Tags und Kategorie-Filter, rechts Beschreibung, Metadaten, Inhalt,
  Zusatzdateien und Änderungshistorie mit dem jeweiligen Stand. Legt oder ändert das LLM einen Skill, aktualisiert
  sich die Übersicht selbst (nach dem Commit, nicht bei Rollback). Löschen geht hier auch ohne den Schalter
  „Löschen erlauben“ – der gilt nur für das LLM.
* Die H2-Datei ist exklusiv gesperrt, solange die App läuft. Wer parallel mit IntelliJ o.ä. hineinschauen will,
  hängt `;AUTO_SERVER=TRUE` an die JDBC-URL.

### Memories – Gedächtnis für frühere Aktionen

Memories ergänzen die Skills: Ein Skill sagt, *wie* ein Aufgabentyp abläuft (`ticket-review`), eine Memory hält fest,
*was* bei einem konkreten Durchlauf passiert ist – „Ticket ABC-123 reviewt: Akzeptanzkriterien fehlen, an PO zurück“.
Hier gehören die Einmal-Details hinein, die ein Skill bewusst nicht enthält: Ticket-/PR-Nummern, Ergebnis,
Entscheidungen, Datum.

* **Anlegen:** Nach einer nennenswerten Aktion (Ticket reviewt, Fehler behoben, PR erstellt, Entscheidung mit dem
  Nutzer) legt das LLM mit `memories_save` eine Memory an: `title` (eine Zeile), `content` (Markdown: Ausgangslage,
  Vorgehen, Ergebnis, offene Punkte) und optional `project` (Name aus `projects_list`), `skill` (die
  Skill-Registrierung, nach der gearbeitet wurde), `reference` (Ticket-Key, PR, Commit) und `tags`. Gibt es zum selben
  Bezug schon Memories, nennt die Antwort sie und verweist auf `memories_update`.
* **Nachtragen:** `memories_update` mit `append` hängt einen datierten Nachtrag an (z.B. Ergebnis nach Rückmeldung);
  `content` ersetzt den Inhalt, die übrigen Felder lassen sich einzeln ändern (leerer Text entfernt sie).
* **Suchen:** `memories_search` zerlegt den Suchtext in Begriffe und sucht in Titel, Inhalt, Tags, Bezug, Projekt und
  Skill; Treffer werden nach Anzahl getroffener Begriffe gewichtet (Titel und Bezug doppelt), dann nach Datum. Filter:
  `project`, `skill` (z.B. alle früheren Ticket-Reviews), `tag`, `days`, `limit` (Standard 5, max. 50). Ohne Suchtext
  kommen die neuesten. `memories_view` lädt eine Memory vollständig.
* **Dateien:** `memories_attach_file` hängt Belege wie Screenshots, Logs oder Exporte an (beliebiger Inhalt, ohne
  Größengrenze; `source_path`, `content_base64` oder `file_content`, gleicher `file_path` ersetzt),
  `memories_remove_file` entfernt sie. `memories_view` mit `file_path` zeigt Text bzw. speichert Binäres lokal (wie
  bei den Skills; Freigabe im Modul Memories unter „Dateien anhängen aus und speichern in“). Anhängen und Entfernen
  gelten als Änderung der Memory – temporäre gehen ohne Freigabe.
* **Ablage:** im Backend neben den Skills (Tabelle `memory` in derselben Datenbank, Spring Data JPA mit
  `MemoryRepository`/`MemoryService`), je Benutzerkonto (E-Mail) – andere Benutzer sehen sie nur, wenn sie
  [geteilt](#skills-und-memories-teilen) sind; globale Memories gibt es nicht. GraphQL: `memories`, `memory`, `memorySearch`, `memoryView`, `memoryFile`, `memoryFileView`,
  `saveMemory`, `updateMemory`, `attachMemoryFile`, `removeMemoryFile`, `deleteMemory`, Subscription
  `memoriesChanged`.

#### Dateiablage für Anhänge

Inhalte von Skill-Anhängen und Memory-Dateien liegen nicht in der Datenbank, sondern als Dateien im Datenverzeichnis
des Backends (eingebettet: Datenordner der App; Server: `devtools.server.home`):

```
blobs/<e-mail>/<sha256>   Dateien des Benutzers (Skills und Memories)
blobs/GLOBAL/<sha256>     Anhänge globaler Skill-Vorlagen
```

Die Datenbank hält nur Pfad, Größe, Medientyp und Hash; gleicher Inhalt liegt je Eigentümer nur einmal. Beim
Übernehmen einer Vorlage bzw. beim Veröffentlichen wird der Inhalt in das andere Verzeichnis kopiert (Hardlink, wo
möglich). Nicht mehr verwendete Inhalte löscht das Backend nach dem Commit; abgebrochene Uploads und verwaiste Inhalte
räumt es kurz nach dem Start und dann täglich auf (ab einem Tag Alter). **Backup:** `blobs/` gehört zur Datenbank dazu.

Übertragen wird über HTTP statt GraphQL (`Authorization: Bearer <Token>` wie bei GraphQL, Pfade je
[API-Version](#api-versionen) unter `/api/v<n>/blobs`, hier ohne Präfix): `POST /blobs/uploads`,
dann Teile zu 4 MB per `PUT /blobs/uploads/<id>?offset=<n>`, abgeschlossen mit `POST /blobs/uploads/<id>/complete`
(liefert den SHA-256); angehängt wird anschließend per GraphQL (`attachSkillFile`, `attachMemoryFile`). `GET
/blobs/<sha256>` liefert den Inhalt – eigene Dateien, die der globalen Vorlagen und die Anhänge der für den Benutzer
geteilten Skills und Memories, sonst keine fremden. Durch die Teile
greift keine Grenze je Anfrage (WildFly `max-post-size`, Reverse-Proxy); ein Proxy muss Anfragen bis 4 MB durchlassen
(nginx z.B. `client_max_body_size 8m;`).
* **Schalter:** „Anlegen und Nachtragen erlauben“ (Standard an), „Löschen erlauben“ (Standard aus, nur für das LLM –
  im Tab **Memories** der App geht Löschen immer), „Max. Zeichen je Memory“ (Standard 20 000).
* **Sparsam ausgeliefert:** Standard 5 Treffer mit einer Zeile plus kurzem Ausschnitt; bei genau einem Treffer kommt
  die Memory direkt vollständig.
* **Typ:** `PERMANENT` (Standard), `TEMPORARY` (nur ausdrücklich, für Zwischenstände) oder `INVOCATION` (Rückruf, siehe
  unten). Temporäre und Rückruf-Memories darf das LLM ohne die Schalter anlegen, ändern und löschen.

### Skills und Memories teilen

Eigene Skills und Memories lassen sich auf dem Team-Server freigeben – für **einen anderen Benutzer**, für **alle
Benutzer einer Rolle** oder für **alle**. Anders als die [Kooperation](#kooperation-zwischen-instanzen-und-geräten)
(einmalige Kopie an eine Adresse) bleibt das Geteilte beim Eigentümer: Die Empfänger sehen immer den aktuellen Stand,
schreibgeschützt, bis die Freigabe zurückgenommen wird.

**Web-UI des Team-Servers:** Die Seiten **Skills** und **Memories** bieten dasselbe wie die Tabs der Desktop-App –
suchen und filtern, ansehen, bearbeiten, löschen, freigeben; bei Skills außerdem anlegen, Dateien (hochladen,
herunterladen, Text bearbeiten, entfernen), Historie und mit „Vorlagen veröffentlichen“ globale Vorlagen; bei Memories
Dateien ansehen, herunterladen und entfernen. Die Knöpfe richten sich nach denselben Tool-Rechten wie die GraphQL-API
(z.B. `skills_update`, `memories_delete`). Änderungen durch das LLM erscheinen nach dem Neuladen der Seite.

* **LLM:** `skills_share(name, users, roles, everyone, revoke)` bzw. `memories_share(id, …)` – Benutzer per Anmeldename
  oder E-Mail, Rollen per Name; ohne Ziele zeigt das Tool die bestehenden Freigaben, `revoke=true` nimmt zurück. Vor
  dem Freigeben fragt die App den Nutzer (MCP-Elicitation oder Dialog), Zurücknehmen geht ohne Rückfrage. Schalter
  „Teilen erlauben“ im Modul Skills bzw. Memories (Standard an); auf dem Server braucht es das Recht auf das Tool.
* **App:** Tab **Skills** bzw. **Memories**, Knopf **Teilen…** – bestehende Freigaben entfernen, Benutzer, Rolle oder
  „Alle Benutzer“ hinzufügen.
* **Empfänger:** Geteilte Skills stehen in `skills_list` mit `+` und „(von …)“, in der App mit Herkunft „geteilt“
  (Filter „Nur mit mir geteilte“). Ein eigener Skill und eine globale Vorlage gleichen Namens gehen vor. Ändert das LLM
  einen geteilten Skill, entsteht wie bei Vorlagen automatisch eine persönliche Kopie samt Zusatzdateien; löschen kann
  ihn nur der Eigentümer. Geteilte Memories erscheinen in `memories_search` und der Übersicht („geteilt von …“) und
  lassen sich samt Dateien lesen, aber nicht ändern, löschen oder weiter teilen. Rückrufe (`INVOCATION`) lassen sich
  nicht teilen.
* **Rechte:** Benutzer und Rollen darf jeder als Ziel angeben, „alle“ nur mit dem Systemrecht **Mit allen teilen**
  (`shares.all`). Mögliche Ziele (aktive Benutzer mit E-Mail und Rollen) liefert `shareTargets` auch ohne
  `users.manage`.
* **Ablage:** Tabelle `item_share` in der Skill-Datenbank (Art, ID, Eigentümer, Ziel `USER`/`ROLE`/`ALL`, E-Mail bzw.
  Rollenname). Wird eine Rolle umbenannt, wandern ihre Freigaben mit; wird sie gelöscht, entfallen sie, ebenso alle
  Freigaben eines gelöschten Skills bzw. einer gelöschten Memory. GraphQL: `skillShares`, `memoryShares`,
  `shareTargets`, `shareSkill`, `shareMemory`; `SkillSummary.scope` kennt `SHARED`, `SkillSummary.owner` und
  `MemoryEntry.owner` nennen den Eigentümer.

### Rückrufe – Ergebnis lang laufender Aktionen an das LLM

Wartet eine Aufgabe auf etwas, das dauert (die Antwort eines anderen Nutzers, später weitere Aktionen), soll die
Sitzung nicht blockieren – und der Zusammenhang darf nicht verloren gehen, wenn Claude Code inzwischen geschlossen
wurde. Dafür gibt es den **Invocation-Service** (`core/InvocationService`):

1. Das LLM legt vor der Aktion eine Memory vom Typ **`INVOCATION`** an: Titel = worauf gewartet wird, Inhalt = kurz,
   was dann zu tun ist (`memories_save(type=INVOCATION, …)`).
2. Es gibt die Memory-ID dem Tool der Aktion (Parameter `invocation`, z.B. `share_send`). Das Modul meldet damit einen
   Rückruf an – optional mit Ablauf (danach kommt der Rückruf als „keine Rückmeldung“).
3. Ist die Aktion fertig, löst das Modul den Rückruf aus. Die App stellt ihn als `<channel>`-Nachricht mit den
   Attributen `invocation` und `memory` zu – Ergebnis plus hinterlegte Memory – und zwar an **alle** gerade
   verbundenen Sitzungen (stdio-Proxy). Ist keine verbunden, bleibt er liegen (`~/.devtools-mcp/invocations.json`,
   übersteht Neustarts) und geht an die nächste Sitzung, die sich verbindet.
4. Nach der Zustellung entfernt die App den Rückruf und löscht die Memory, sobald kein anderer Rückruf mehr an ihr
   hängt.

Module können Rückrufe auch selbst anlegen und sofort auslösen (`InvocationService.notify`) – so meldet die Kooperation
eingehende Angebote auch einer später gestarteten Sitzung. `invocations_list` zeigt wartende und noch nicht
zugestellte Rückrufe, `invocations_cancel` bricht einen ab. Der stdio-Proxy holt Ereignisse erst, nachdem Claude Code
die Sitzung initialisiert hat – vorher gingen sie verloren, ein Rückruf gilt mit der Zustellung aber als erledigt.

### Kooperation zwischen Instanzen und Geräten

Zwei Claude-Instanzen auf verschiedenen Rechnern tauschen Kontext aus – zwei Nutzer, oder ein Nutzer mit mehreren
Geräten. Übertragen wird über einen **MQTT-5-Broker** – standardmäßig den des Backends ([HiveMQ CE im Team-Server bzw.
im eingebetteten Backend](#mqtt-broker-für-die-kooperation)), alternativ einen eigenen (z.B. HiveMQ Cloud, Mosquitto) –
und nur mit **Zustimmung beider Nutzer**:

1. **Nutzer 1 sendet.** `share_send(to, title, note, memories, skills, files, invocation)` packt eine Notiz (Stand,
   Ergebnisse, offene Punkte), Memories (Nummern, mit angehängten Dateien), Skills (mit Zusatzdateien und Anhängen)
   und Dateien zu einem Angebot; Anhänge zählen zur „Max. Größe je Angebot“. Bevor
   etwas den Rechner verlässt, bestätigt Nutzer 1 es selbst – im MCP-Client (Elicitation) oder per Dialog der App
   (*Rückfrage beim Senden und Annehmen*, `auto`/`client`/`app`). Mit `invocation` kommt die Antwort als Rückruf.
2. **Die App von Nutzer 2 meldet es.** Das Angebot landet im Eingang (`share_inbox`, `share_view`) und geht als Rückruf
   an seine Sitzungen – auch an eine, die er erst später startet.
3. **Nutzer 2 nimmt an.** `share_accept` fragt ihn ebenfalls selbst; alternativ in der App unter *Module → Kooperation
   → Aktionen → Annehmen/Ablehnen* (der Klick ist die Zustimmung). Übernommen wird so:
   * Notiz und Memories → **temporäre Memories** (Tag `geteilt`, mit Herkunftsvermerk) – dauerhaft macht sie der
     Empfänger bei Bedarf selbst; angehängte Dateien hängen wieder an der neuen Memory,
   * Skills → eigene Skills; gibt es den Namen schon, als `<name>-<absender>` – nie überschrieben,
   * Dateien → je Angebot ein eigener Ordner unter *Empfangene Dateien ablegen in* (Standard
     `~/.devtools-mcp/share-received`), nichts wird überschrieben.

   `share_decline` lehnt ab. In beiden Fällen erfährt Nutzer 1 die Antwort (`kind=accepted`/`declined`, mit Kommentar),
   der Inhalt wird beim Empfänger danach nicht mehr aufbewahrt.

**Broker.** Ist im Modul kein Broker eingetragen, fragt die App das Backend (GraphQL `broker`) und meldet sich dort mit
dem Token ihres Benutzerkontos an; Adresse ist die E-Mail des Kontos, das Präfix gibt der Server vor, und der Broker
prüft jeden Absender. Ist dort keiner eingeschaltet, sagt `share_peers` bzw. „Verbindung testen“, was fehlt. Ein eigener
Broker wird als `mqtts://host:8883`, `mqtt://host:1883`, `wss://host/mqtt` oder `ws://host:8000/mqtt` eingetragen,
optional mit Benutzer, Passwort, Präfix und eigener Adresse.

**Topics und Sitzung.** Je Instanz eine Verbindung mit stabiler Client-ID und persistenter Sitzung (`cleanStart=false`,
*Aufbewahrung beim Broker*, Standard 7 Tage): Angebote an eine gerade getrennte Instanz stellt der Broker zu, sobald sie
sich wieder verbindet. Topics unter dem Präfix (Standard `devtools-mcp`): `…/inbox/<adresse>` (QoS 1) und
`…/presence/<adresse>/<instanz>` (retained, Testament „offline“) – `share_peers` zeigt daraus, wer online ist. Weitere
eigene Geräte haben dieselbe Adresse; jedes bekommt das Angebot, die sendende Instanz ignoriert ihr eigenes.

**Sicherheit.**
* *Broker des Backends*: Anmeldung mit dem Benutzerkonto, jeder liest nur seinen eigenen Eingang, und der Broker
  stempelt den geprüften Absender – Angebote unter fremdem Namen verwirft die App.
* *Team-Schlüssel (Ende-zu-Ende)*: gemeinsames Passwort aller Beteiligten; Nachrichten werden mit AES-256-GCM
  verschlüsselt (Schlüssel per PBKDF2 aus Passwort und Präfix), der Broker sieht nur Adressen. Nachrichten ohne oder mit
  anderem Schlüssel werden verworfen. Für einen eigenen Broker ohne Absenderprüfung empfohlen, zusammen mit TLS und
  Zugriffsregeln am Broker.
* *Austausch nur mit*: Adresse, `@domain` oder `domain` je Zeile – gilt für Senden und Empfangen.
* Dateien nur aus *Dateien senden aus* (inkl. Unterverzeichnissen, auch über Symlinks nicht hinaus), *Max. Größe je
  Angebot* (Standard 1024 KB) beim Senden und Empfangen – größere lehnt der Empfänger automatisch ab.
* Angebote sind Inhalte anderer Menschen: Das LLM soll sie als Information behandeln, nie selbst annehmen oder
  weitersenden; angenommen wird nur nach Bestätigung durch den Nutzer.
* Eingang und Ausgang stehen in `~/.devtools-mcp/share-state.json` (Inhalt nur bis zur Entscheidung).

### Hinweise des Servers: Skills und Memories finden das LLM

Damit das LLM nicht ohne das vorhandene Wissen loslegt, hängt der Server (`RecallHints`) an Tool-Ergebnisse kurze
Zeilen „[DevTools] …“ – nur bei einem Treffer, jeder Skill und jede Memory höchstens einmal je MCP-Session:

| Auslöser | Hinweis |
|---|---|
| Tool, für das ein Skill registriert ist (`triggers`) | „Registrierter Skill für ticket_get: ticket-review – …“ |
| Argument enthält einen Bezug einer Memory (z.B. `ABC-123`) | „Frühere Aktionen zu abc-123: #12 2026-10-01 …“ |
| `skills_view` | frühere Durchläufe dieses Skills (Memories mit `skill`) |
| `skills_list` mit Suchtext | passende Memories |
| `memories_search` mit Suchtext | passende Skills |

Registrierungen und Bezüge hält die App im Speicher und lädt sie bei jeder Änderung neu (eigene Schreib-Tools sofort,
andere Apps über `skillsChanged`/`memoriesChanged`) – ein Tool-Aufruf ohne Treffer kostet keinen Backend-Zugriff.
Zahlen in Argumenten zählen nur unter ID-artigen Namen (`id`, `number`, `pr`, `key` …), nicht etwa `limit`. Die
Hinweise beschreiben nur den Zustand („per skills_view ladbar“), weil Clients Aufforderungen in Tool-Ergebnissen
misstrauen. Abgeschaltete Module bzw. Lese-Tools liefern keine Hinweise.

### Skripte – eigene Tools zur Laufzeit

Eigene Tools lassen sich ohne Build und ohne Neustart als **Skript in Groovy, Java oder Gherkin** ergänzen: Jedes
Skript wird ein Modul mit Tools, Einstellungsformular und optionalen Instructions. Gherkin beschreibt Abläufe aus
vorhandenen Tools ganz ohne Programmcode. Speichern lädt es sofort, Löschen entfernt seine
Tools – verbundene Clients bekommen `tools/list_changed`. In der Modulliste erscheint es wie ein eingebautes Modul
(„· Skript“), mit Schalter, Tool-Schaltern, Formular und Aufrufprotokoll.

#### Groovy (DSL)

```groovy
// devtools: compileStatic                  // optional: Typprüfung wie in Java (siehe unten)
module {
    name 'Jira-Helfer'                       // Anzeigename (optional, Standard: Skriptname)
    description 'Eigene Jira-Abfragen'       // Pflicht
    instructions 'Für Jira-Fragen im Team X diese Tools verwenden.'
    setting 'baseUrl', 'Basis-URL', URL, required: true
    setting 'token', 'API-Token', SECRET     // verschlüsselt gespeichert, wie bei eingebauten Modulen
}

tool('open_issues') {                        // → jira_open_issues (Skriptname = Modul-ID = Präfix)
    description 'Offene Issues eines Projekts'
    param 'project', String, 'Projektschlüssel'
    param 'limit', Integer, 'Höchstens so viele', required: false
    readOnly true                            // MCP-Hinweise: readOnly, destructive, idempotent, openWorld
    execute { args, cfg ->
        progress "Frage ${cfg.baseUrl} ab …"
        def url = "${cfg.baseUrl}/rest/api/2/search?jql=project=${args.project}".toURL()
        def json = new groovy.json.JsonSlurper().parse(url) as Map
        (json.issues as List<Map>).collect { [key: it.key, summary: (it.fields as Map).summary] }  // sonst JSON
    }
}
```

* **DSL:** `module { … }` (Name, Beschreibung, Instructions, `setting key, label, TYP` mit `required`,
  `defaultValue`, `help`, `options`), `tool('name') { … }` mit `description`, `param name, Typ, Beschreibung`
  (`String`, `Integer`, `Long`, `Double`, `Boolean`, `List`, `Map`; `required: false`, `options: [...]`), MCP-Hinweisen
  und `execute { args -> … }` bzw. `execute { args, cfg -> … }` (`args`/`cfg`: `Map<String, Object>`). In `execute`
  stehen `progress "…"` (MCP-Progress) und `log` zur Verfügung. Die vollständige Referenz liefert `scripts_view` ohne
  Namen bzw. der Reiter *Referenz* in der App. Ältere Skripte mit `run { … }` statt `execute` laufen weiter (nur ohne
  Typprüfung – statisch bindet Groovy `run` an `Closure.run()`).
* **Typprüfung:** Groovy ist standardmäßig dynamisch – Tippfehler und unbekannte Methoden fallen erst beim Aufruf auf.
  Eine Zeile `// devtools: compileStatic` prüft das ganze Skript (eigene Klassen, DSL, `execute`-Blöcke) beim
  Übersetzen wie Java und übersetzt es statisch; `// devtools: typeChecked` prüft nur. Die DSL trägt dafür
  `@DelegatesTo`/`@ClosureParams`. Werte aus `args`/`cfg` sind `Object` und brauchen für Methodenaufrufe einen Cast
  (`(args.project as String).toUpperCase()`); ohne Parameter `execute { … }` statt `{ -> … }`. Auch mit Prüfung bleibt
  Groovy-Semantik: `7 / 2` ist `3.5` (ganzzahlig `7.intdiv(2)`), `==` vergleicht Inhalte, `"…$x"` ist ein Platzhalter.
  Die Vorlage für neue Skripte hat die Anweisung schon drin.

#### Java

Echtes Java, übersetzt mit `javac` aus dem JDK: eine Quelldatei mit einer `public class`, die `ToolModule` implementiert
– dieselbe API wie eingebaute Module und Plugins (siehe [Eigenes Modul schreiben](#eigenes-modul-schreiben)). Tools sind
`@Tool`-Methoden, erzeugt mit `ToolBeans.callbacks(…)`, `@ToolHints` setzt die MCP-Hinweise; weitere (auch
verschachtelte) Klassen in derselben Datei sind erlaubt.

```java
import java.util.List;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import systems.grebe.devtools.mcp.core.*;

public class Jira implements ToolModule {
    public String id() { return "jira"; }                      // wird durch den Skriptnamen ersetzt
    public String displayName() { return "Jira-Helfer"; }
    public String description() { return "Eigene Jira-Abfragen"; }
    public List<ConfigField> configSchema() {
        return List.of(ConfigField.of("baseUrl", "Basis-URL", FieldType.URL).asRequired());
    }
    public List<ToolCallback> createTools(ModuleConfig config) {
        return ToolBeans.callbacks(new Tools(config.getString("baseUrl", "")));
    }

    public static class Tools {
        private final String baseUrl;
        Tools(String baseUrl) { this.baseUrl = baseUrl; }

        @Tool(name = "open_issues", description = "Offene Issues eines Projekts")
        @ToolHints(readOnly = true)
        public String openIssues(@ToolParam(description = "Projektschlüssel") String project) {
            return "Issues für " + project + " auf " + baseUrl;
        }
    }
}
```

* **Übersetzen:** im Speicher mit `-proc:none` (kein Annotation-Processing) und `-parameters` (Spring AI braucht die
  Parameternamen), gegen alle Bibliotheken der App. Läuft die App als Fat-Jar (`java -jar`), entpackt sie dafür
  einmal je Jar-Version `BOOT-INF/classes` und `BOOT-INF/lib` nach `<java.io.tmpdir>/devtools-mcp-javac/` (rund
  150 MB, dauert beim ersten Java-Skript ein, zwei Sekunden). Jedes Skript bekommt einen eigenen ClassLoader.
* **Voraussetzung:** Die Desktop-App muss mit einem **JDK** laufen (eine reine JRE hat keinen `javac`) – sonst meldet
  das Speichern das. Das Backend parst Java-Skripte nur (`JavacTask#parse`, ohne Klassenpfad) und liest die
  Beschreibung aus `description()` mit `return "…";`; läuft es ohne JDK, entfällt die Prüfung dort.
* **Zeitlimit:** Java-Code wird nicht instrumentiert – lange Schleifen sollten `Thread.interrupted()` prüfen; ein
  Ergebnis nach Ablauf des Zeitlimits wird verworfen.

#### Gherkin

Feste Abläufe aus vorhandenen Tools – aufrufen, Ergebnis prüfen, Werte weitergeben – ohne Programmcode, in der
Sprache von Cucumber. Die `Funktionalität` ist das Modul, jedes `Szenario` ein Tool:

```gherkin
# language: de
Funktionalität: Schnellcheck
  Prüft ein Repository lokal.

  @readOnly
  Szenario: Branch prüfen
    Prüft Arbeitsverzeichnis und Unit-Tests.
    <repo>: Repository-Name, z.B. web-core

    Wenn ich das Tool "git_status" aufrufe:
      | repository | <repo> |
    Dann enthält das Ergebnis "Arbeitsverzeichnis sauber"
    Wenn ich das Tool "build_test" aufrufe:
      | project | <repo> |
    Dann enthält das Ergebnis "BUILD ERFOLGREICH"
    Und ich merke mir "Tests: (\d+) gesamt" aus dem Ergebnis als tests
    Und ich gebe "<repo>: ${tests} Tests, alle grün." aus
```

→ Tool `schnellcheck_branch_pruefen(repo)` (Skriptname `schnellcheck`).

* **Abbildung:** Name der Funktionalität = Anzeigename, Freitext darunter = Beschreibung des Moduls. Aus dem
  Szenario-Namen wird der Tool-Name („Branch prüfen“ → `branch_pruefen`), der Freitext darunter ist die
  Tool-Beschreibung. **Platzhalter** `<name>` in Schritten, Tabellen und DocStrings werden Tool-Parameter (Text,
  Pflicht); eine Zeile `<name>: Beschreibung` unter dem Szenario beschreibt sie, `<name>: optional – …` macht sie
  optional. Tags `@readOnly`, `@destructive`, `@idempotent` (an Funktionalität, Regel oder Szenario) werden
  MCP-Hinweise. `Grundlage` (Background) läuft vor jedem Szenario, auch in einer `Regel`; Szenariogrundrisse mit
  `Beispiele` gibt es nicht – die Werte kommen als Parameter. Ohne `# language: …` gilt Deutsch.
* **Eingebaute Schritte** (nach `Angenommen`/`Wenn`/`Dann`/`Und`/`Aber`, als Cucumber Expressions): Tool aufrufen
  (`ich rufe das Tool "…" auf` / `ich das Tool "…" aufrufe`, auch wiederholt `… alle 30 Sekunden …, bis das Ergebnis
  "…" enthält`), das Ergebnis prüfen (`enthält das Ergebnis "…"`, `… nicht`, `passt das Ergebnis zu "regex"`,
  `ist das Ergebnis "…"` – jeweils auch als `das Ergebnis enthält …`), Variablen (`ich merke mir das Ergebnis als x`,
  `ich merke mir "regex" aus dem Ergebnis als x` – Gruppe 1, `ich setze x auf "…"`, verwendet als `${x}`), Ausgaben
  (`ich gebe "…" aus`, `ich gebe das Ergebnis aus`) und `ich warte 10 Sekunden`. Die vollständige Liste mit
  Beispielen steht in der Referenz (`scripts_view` ohne Namen).
* **Tool-Argumente** als Tabelle `| parameter | wert |` ohne Kopfzeile oder als DocString mit einem JSON-Objekt.
  Text-Werte werden nach dem Eingabeschema des Ziel-Tools umgewandelt (`"5"` → 5, `"ja"` → true, `"a, b"` → Liste),
  ein leerer Wert lässt den Parameter weg, unbekannte Parameter werden abgelehnt. Platzhalter und Variablen stehen in
  Anführungszeichen, Tabellen oder DocStrings; in regulären Ausdrücken zählen ihre Werte als Text.
* **Beim Speichern** (`GherkinScriptCompiler`) wird jeder Schritt einem eingebauten Schritt zugeordnet – unbekannte
  oder mehrdeutige Schritte, ungesetzte Variablen, Ergebnis-Prüfungen ohne vorherigen Tool-Aufruf, ungültige reguläre
  Ausdrücke, Tabellen ohne zwei Spalten und DocStrings ohne JSON-Objekt fallen mit Zeile auf. Tools, die gerade nicht
  aktiv sind, ergeben nur einen **Hinweis** in der Meldung (sie können später kommen, etwa aus einem anderen Skript).
* **Beim Aufruf** laufen die Schritte nacheinander im Thread des Aufrufers: Aufgerufen werden nur **aktive** Tools
  (Modul- und Tool-Schalter), mit denselben Freigaben wie direkt und mit Eintrag im Aufrufprotokoll – aber ohne die
  Skill-/Memory-Hinweise, die gelten dem äußeren Aufruf (`ToolRegistry#activeTool`). Das Ergebnis enthält die
  Ausgaben und den Ablauf mit den (gekürzten) Ergebnissen der aufgerufenen Tools; schlägt ein Schritt fehl, kommt
  derselbe Ablauf bis dahin als Fehler mit Zeile. Skripte, die sich gegenseitig aufrufen, brechen nach fünf Ebenen ab.

#### Für alle Sprachen

* **Ablauf:** Vor dem Speichern übersetzt die Desktop-App das Skript und wertet die Definition aus (Groovy: Code auf
  oberster Ebene, Java: Konstruktor; Zeitlimit 10 s; Gherkin: Schritte zuordnen) – Fehler kommen mit Zeile zurück,
  gespeichert wird dann nichts. Das Backend prüft zusätzlich die **Syntax**, ohne etwas auszuführen (Groovy: nur
  Parsen bis zum AST, `@Grab` abgeschaltet; Gherkin: Parsen samt der Regeln oben, nicht die Schritte) – so landet
  auch aus der Web-UI kein unübersetzbares Skript in der Ablage. Ein Skript mit Fehler in der Definition steht mit
  seinem Fehler in der Modulliste. Die Sprache gehört zum Skript (`scripts_save` mit `language: java` bzw.
  `gherkin`; ohne Angabe bleibt sie, neue Skripte sind Groovy).
* **Ablage im Backend** (eingebettet oder Team-Server, Tabellen `script`/`script_revision` in der Skill-Datenbank):
  Quelltext, Beschreibung und **Historie** je Änderung. Eigentümer wie bei den Skills: eigene Skripte je
  Konto-E-Mail, dazu **globale Vorlagen**, die Benutzer mit dem Recht „Vorlagen veröffentlichen“ im Tab **Skripte**
  veröffentlichen und zurückziehen – sie laufen danach in den Desktop-Apps *aller* Benutzer. Ein eigenes Skript verdeckt die Vorlage gleichen Namens. Das
  Backend übersetzt nichts; ausgeführt wird nur in der Desktop-App. Änderungen (auch aus anderen Desktop-Apps) meldet die
  Subscription `scriptsChanged`, die App lädt dann nur geänderte Skripte neu.
* **Namen:** 2–32 Kleinbuchstaben/Ziffern (`jira`, `deploy2`) – der Name ist Modul-ID und Tool-Präfix und darf
  keinem eingebauten Modul oder Plugin gehören.
* **Bearbeiten in der App:** Tab **Skripte** – links die Skripte mit Sprache, Herkunft, Revision und Zustand, rechts
  Name und Sprache, Editor (*Prüfen*, *Speichern*), Historie (früheren Stand in den Editor übernehmen) und Referenz.
  Ungespeicherte Änderungen bleiben erhalten, wenn ein Skript woanders geändert wird.
* **Editor wie in IntelliJ** (RichTextFX, `ui.code.CodeEditor`, Logik ohne Oberfläche in `modules.scripts.assist`):
  Syntaxhervorhebung in den Farben von „IntelliJ Light“ (Groovy mit DSL, `args.x`/`cfg.x` und GString-Code; Java;
  Gherkin je `# language:`), Zeilennummern, aktuelle Zeile, passende Klammer; Fehler aus *Prüfen*/*Speichern* mit
  „Zeile N“ werden in der Zeile rot unterwellt, bis sich der Text ändert. **Autovervollständigung** öffnet sich beim
  ersten Buchstaben eines Wortes, nach `.` und in Gherkin nach dem Schritt-Schlüsselwort (sonst Strg+Leertaste; bei
  genau einem Treffer fügt Strg+Leertaste ihn direkt ein). Gefiltert wird wie in IntelliJ mit CamelHumps (`gSN` →
  `getScriptName`), Enter fügt ein, Tab ersetzt das Wort bis zum Ende, Klassen werden dabei importiert.
  * *Groovy:* je Block die passende DSL (`module`/`tool` oben, `description`/`setting` …, `param`/`execute` …),
    Feldtypen und Optionen an Argumentstellen, in `execute` Variablen, `progress`, `log`, Klassen; nach `args.` die
    Parameter des Tools, nach `cfg.` die Einstellungen. Nach einem Punkt die Member des Typs davor samt GDK-Methoden
    (`each`, `collect` …) und Groovy-Eigenschaften – Typen aus Deklarationen, `new`, Literalen, Casts und ganzen
    Aufrufketten.
  * *Java:* semantisch über javac (Analyse mit Platzhalter an der Schreibmarke, auch bei halbfertigem Code): Member mit
    Generics und Sichtbarkeit, Variablen und Felder im Gültigkeitsbereich, Pakete in Imports, Annotationen.
  * *Gherkin:* Schlüsselwörter, die eingebauten Schritte in der passenden Satzstellung (`Wenn ich das Tool … aufrufe`,
    `Dann enthält das Ergebnis …`), Tool-Namen der aktiven Tools in `Tool "…"`, ihre Parameter in der Tabelle darunter,
    Platzhalter `<name>`, Variablen `${name}`, Tags und Sprachen.

  Typen kommen aus dem Symbolmodell von javac über die Klassendateien – es werden keine Klassen geladen und keine
  Reflection verwendet; ohne JDK fallen nur die Typinformationen weg. Beim Öffnen des Tabs wärmt die App Klassenindex
  (~39 000 Klassen, ~0,5 s), javac (~1 s) und die Liste im Hintergrund vor; danach braucht eine Groovy-Liste wenige
  Millisekunden, eine Java-Liste (volle Analyse) etwa 70–300 ms. Weitere Kürzel: Enter rückt passend ein (`{|}` wird
  aufgeklappt), Klammern und Anführungszeichen paarweise, Tab/Umschalt+Tab, Strg+/ (auch Strg+#) kommentiert,
  Strg+D verdoppelt.
* **Web-UI des Team-Servers:** Seite **Skripte** – eigene Skripte und globale Vorlagen ansehen, anlegen (Groovy, Java
  oder Gherkin), bearbeiten (mit Syntaxprüfung), Historie, löschen; mit dem Recht „Vorlagen veröffentlichen“ auch
  Vorlagen veröffentlichen und zurückziehen.
  Ohne Ausführung ermittelt der Server die Beschreibung aus dem Quelltext (fester Text, sonst bleibt die bisherige).
  Ob ein Skript lädt und welche Tools entstehen, zeigt die Desktop-App, die Änderungen sofort übernimmt.
* **Ohne erreichbaren Team-Server:** Nach jedem Abgleich speichert die App den Stand verschlüsselt in
  `scripts-cache.json` (nur für den Server und Benutzer, von dem er stammt). Ist der Server beim Start nicht
  erreichbar, lädt sie die Skripte von dort („offline“ in Liste und `scripts_list`) und gleicht ab, sobald er wieder antwortet.
* **Sicherheit:** Skripte laufen ohne Sandbox mit allen Rechten der App (Dateisystem, Netz, Prozesse, alle
  Bibliotheken der App). Deshalb darf das LLM Skripte nur mit den Schaltern *LLM darf Skripte anlegen und ändern* bzw.
  *… löschen* (Standard aus) schreiben; Lesen (`scripts_list`, `scripts_view`) ist immer dabei. Auf einem Team-Server
  bedeutet eine globale Vorlage Code auf allen angebundenen Rechnern – das Recht „Vorlagen veröffentlichen“ daher
  sparsam vergeben.
  Gherkin-Skripte führen keinen eigenen Code aus, können aber jedes aktive Tool aufrufen – also auch schreibende wie
  `container_rm` oder `git_reset`, soweit sie eingeschaltet sind.
* **Zeitlimit** je Tool-Aufruf (Modul *Skripte*, Standard 300 s): danach wird der Aufruf unterbrochen. Groovy-Skripte
  werden mit `@ThreadInterrupt` übersetzt, damit auch Endlosschleifen abbrechen; blockierendes I/O ohne
  Interrupt-Unterstützung bricht das nicht ab.
* Jedes Groovy- und Java-Skript hat einen eigenen ClassLoader (Elternteil: die App), der beim Entfernen freigegeben
  wird. Aufrufe können parallel laufen – Zustand zwischen Aufrufen nicht in Skript-Variablen oder Feldern halten
  (Gherkin-Variablen gelten ohnehin nur für einen Aufruf).

### Instructions für das LLM

Beim `initialize` schickt der Server MCP-`instructions`, die Clients wie Claude Code in den System-Prompt übernehmen.
Sie legen fest, **wann welches Tool statt eines Shell-Befehls** zu verwenden ist – z.B. `git_status` statt
`git status`, `build_test` statt `./gradlew test`, `container_list` statt `podman ps`. `ServerInstructions` setzt den
Text aus einem allgemeinen Vorrang-Hinweis, dem optionalen `spring.ai.mcp.server.instructions` und den
`instructions()` aller Module zusammen (Reihenfolge wie die Modulliste). Ein eigenes Modul ergänzt seine Hinweise
über `ToolModule#instructions()`.

Die Instructions werden bei **jedem `initialize`** neu gebaut: Das MCP-SDK friert den Text beim Serveraufbau ein,
deshalb liegt um den WebFlux-Transport eine Hülle (`core/LiveInstructionsTransport`), die im Session-Aufbau das
`InitializeResult` mit dem aktuellen Text ersetzt. Installierte, aktivierte oder entfernte Plugins sind so für jede
**neue** Client-Session sofort berücksichtigt; dasselbe gilt für die `instructions` von Skripten. Eine
bestehende Session behält den Text ihres `initialize` – MCP kennt keine Änderungsbenachrichtigung für Instructions;
der Client muss neu verbinden. Abgeschaltete eingebaute Module sind enthalten, die Texte sind bedingt formuliert
(„wenn angeboten“), die aktuell verfügbaren Tools liefert weiterhin `tools/list`. Codeänderungen an eingebauten Texten
brauchen natürlich einen Neustart der App.

Nicht jeder Client übernimmt die Instructions (Hermes z.B. wertet nur die Tool-Beschreibungen aus). Deshalb endet
zusätzlich **jede** Tool-Beschreibung mit der Grundregel ihres Moduls (`core/ShellHints`) und nennt, wo es einen
gibt, den ersetzten Befehl („Statt `git status` in der Shell verwenden.“, „Statt `podman ps -a` verwenden.“).
Ein Integrationstest prüft das für alle Tools; neue `@Tool`-Methoden brauchen `+ ShellHints.<MODUL>` am Ende der
Beschreibung.

### Kontext sparen (Modul `context`)

Alles, was DevTools in den Kontext des LLM schreibt, kostet Tokens – in jeder weiteren Runde der Sitzung erneut. Das
Modul „Kontext sparen“ (standardmäßig an) senkt das zentral für alle Module:

| Maßnahme | Wo | Wirkung |
|---|---|---|
| **Ergebnis-Budget**: Ergebnisse über *Höchstlänge* (Standard 12.000 Zeichen ≈ 3.000 Tokens) gehen als Anfang + Ende an das LLM, dazwischen ein Hinweis mit Handle (`r12`); vollständig liegen sie im Speicher | `context/ResultBudget`, `ResultStore` | lange Logs, Diffs, Dumps kosten höchstens das Budget |
| **Nachlesen** statt neu aufrufen: `context_slice(handle, grep=…)` (Treffer mit Zeilennummer und Umgebung) oder `from_line`/`to_line` | `context_slice` | nur die gebrauchte Stelle kommt in den Kontext |
| **Zusammenfassen** mit einem kleinen Modell: `context_digest(handle, focus=…)` – per Sampling über den Client, sonst Claude API (Key im Modul, aus „Modellwahl“ oder `ANTHROPIC_API_KEY`) | `context/Digester` | Überblick über riesige Ausgaben für ein paar hundert Tokens |
| **Aufräumen**: Terminal-Steuerzeichen, überschriebene Fortschrittszeilen; bei Logs und Befehlsausgaben zusätzlich Framework-Frames in Stacktraces (JUnit, Gradle, Reflection, Proxies …), gleiche Zeilen in Folge und Leerzeilen-Serien. Dateien, Diffs und Abfragen bleiben wortgetreu (Liste *Wortgetreu*) | `core/OutputCleaner` | Stacktraces oft auf ein Drittel |
| **Schon gesehen**: liefert ein lesendes Tool (`@ToolHints(readOnly = true)`) in derselben Session mit denselben Argumenten dasselbe wie vor höchstens 10 Minuten, geht nur ein Verweis mit Handle raus | `ResultBudget` | wiederholte `git_status`/`git_log` fast kostenlos |
| **Kompakte Instructions**: je Modul Überschrift plus Kurzfassung (`ToolModule#briefInstructions()`, sonst kurze Instructions ganz oder der erste Satz der Beschreibung); alles Weitere über `context_guide(module)` | `ServerInstructions` | ≈ 33.000 → 7.400 Zeichen je Sitzung |
| **Shell-Hinweise nur einmal** (aus): die Grundregel je Modul steht dann einmal in den Instructions statt in jeder Tool-Beschreibung | `McpRuntime` | ≈ 39.000 Zeichen Tool-Definitionen weniger (alle Module an); nur für Clients, die Instructions übernehmen |
| **Nur Such- und Aufruf-Tools** (aus): der Client sieht nur `context_*` (plus eine Liste), alle übrigen findet das LLM mit `context_find` und ruft sie mit `context_call` auf | `McpRuntime`, `context_call` | Tool-Definitionen von ≈ 170.000 auf wenige tausend Zeichen – für Clients, die alle Tools sofort laden |
| **Stabile Tool-Liste**: ein Neuaufbau tauscht bei unveränderter Definition nur den Aufruf aus – keine `list_changed`-Meldung, der Prompt-Cache des Clients bleibt gültig | `McpRuntime` | weniger Cache-Misses |
| **Code Mode**: `scripts_run` (Schalter im Modul Skripte, aus) führt ein Groovy-Programm aus, das Tools aufruft (`tools.git_status(repository: 'x')`) – nur Ausgabe und Rückgabewert kommen zurück | `scripts/ScriptRunTools` | viele Aufrufe mit langen Zwischenergebnissen → eine kurze Antwort |
| **Fehler mit nächstem Schritt**: „nicht freigegeben“ nennt `permissions_check`, Zeitlimits den Rückruf-Weg | `core/ErrorHints` | weniger Fehlversuche |

**Messen:** Der Reiter „Aufrufe“ zeigt je Aufruf die geschätzten Tokens (bei gekürzten Ergebnissen mit der
Ursprungsgröße) und daneben die Summen je Tool, teuerste zuerst. `context_stats` liefert dasselbe dem LLM, dazu die
Größe der Instructions und der angebotenen Tool-Definitionen. Geschätzt wird mit Zeichen / 4.

Für eigene Module: `briefInstructions()` überschreiben (ein, zwei Sätze, was das LLM ohne Nachfrage wissen muss),
lesende Tools mit `@ToolHints(readOnly = true)` markieren und lange Ausgaben ruhig liefern – gekürzt wird zentral.

## Eigenes Modul schreiben

1. Tool-Klasse mit `@Tool`-Methoden (Spring AI). Rückgabe: kompakter Text für das LLM.

```java
public class JiraTools {
    private final JiraClient client;
    JiraTools(JiraClient client) { this.client = client; }

    @Tool(name = "issue", description = "Liest ein Jira-Ticket inkl. Beschreibung und Kommentaren.")
    public String issue(@ToolParam(description = "Ticket-Schlüssel, z.B. ABC-123") String key) {
        return client.issue(key).toText();
    }
}
```

2. Modul als Spring-Bean – fertig. Formular, Persistenz (inkl. Verschlüsselung von `SECRET`-Feldern),
   Aktivierung, Präfix (`jira_issue`) und Protokollierung übernimmt die App.

```java
@Component
public class JiraModule implements ToolModule {
    public String id() { return "jira"; }
    public String displayName() { return "Jira"; }
    public String description() { return "Tickets lesen und kommentieren."; }

    public List<ConfigField> configSchema() {
        return List.of(
            ConfigField.of("url", "Server-URL", FieldType.URL).asRequired(),
            ConfigField.of("token", "API-Token", FieldType.SECRET).asRequired());
    }

    public List<ToolCallback> createTools(ModuleConfig c) {
        return List.of(ToolCallbacks.from(new JiraTools(new JiraClient(c.require("url"), c.require("token")))));
    }

    @Override
    public ConnectionTestResult testConnection(ModuleConfig c) { /* optional */ }
}
```

Feldtypen: `STRING`, `SECRET`, `INT`, `BOOLEAN`, `URL`, `DIRECTORY`, `DIRECTORY_LIST`, `ENUM`, `STRING_LIST`,
`RECORD_LIST`. Letzterer ist eine Liste gleichartiger Datensätze (z.B. Verbindungen):
`ConfigField.records("connections", "Verbindungen", ConfigField.of("name", …), …)` – die UI zeigt eine Tabelle mit
Hinzufügen/Bearbeiten/Entfernen (Dialog aus denselben Feldern), gelesen wird mit `config.getRecords("connections")`.
Gespeichert wird ein JSON-Array; enthält ein Feld ein `SECRET`, wird der ganze Wert verschlüsselt.

Austauschbare Provider eines Moduls (wie die Ticket-Systeme) beschreibt `ConfigGroup`:
`new ConfigGroup("jira", "Jira").fields(false, felder)` liefert den Schalter `jira.enabled` und die Felder unter
`jira.<feld>` (Beschriftung „Jira: …“). Statt aller Felder untereinander zeigt die UI dann eine Mehrfachauswahl „Aktiv“
und darunter die Einstellungen eines aktiven Providers mit einem Umschalter zwischen ihnen. Felder inaktiver Provider
prüft `validate()` nicht. Die Gruppe ist nur für die Desktop-UI; der Team-Server sieht die Felder wie bisher einzeln.

MCP-Tool-Annotations (`readOnlyHint`, `destructiveHint`, `idempotentHint`, `openWorldHint`) setzt `@ToolHints` an der
Tools-Klasse oder einzelnen `@Tool`-Methoden (Methode hat Vorrang); dafür die Callbacks mit
`ToolBeans.callbacks(beans…)` statt `ToolCallbacks.from(…)` erzeugen. Clients können damit lesende Tools ohne Rückfrage
ausführen und vor verändernden nachfragen; ohne Annotation gilt ein Tool laut Spezifikation als möglicherweise
zerstörerisch. Bisher annotiert: SSH, Datenbanken (JDBC), Datenbank-Branches, Chat. Für Verzeichnis-basierte Module hilft `Workspaces` (Freigabe + Pfad-Guard); wer die global freigegebenen
Verzeichnisse mitbekommen soll, nennt seine Verzeichnisliste in `sharedDirectoryFields()`. Leere Geheimnisse füllt die
App aus dem Modul **Zugangsdaten**: `credentialFields()` leitet die Zuordnung standardmäßig aus
dem Schema ab (je Provider-Gruppe bzw. für die Felder ohne Gruppe: genau ein URL-Feld → erstes Geheimnis, dazu ein Feld
`user`/`username`/`email`/`login`); bei mehreren URLs oder ohne URL-Feld gibt das Modul sie selbst an, z.B.
`CredentialField.of("repositoryUrl", "username", "password")` oder
`CredentialField.of(null, null, "apiKey").withDefaultUrl("https://api.anthropic.com")`; `List.of()` schaltet es ab.

## Plugins

Neue Module lassen sich auch **ohne Änderung an der App** ergänzen – als Plugin-Jar, angelehnt an Bukkit. Plugins liegen
in `~/.devtools-mcp/plugins/` (Tab **Plugins** → *Ordner öffnen*), werden beim Start geladen und lassen sich zur
Laufzeit installieren, aktualisieren, an-/abschalten und entfernen; verbundene Clients erhalten sofort
`tools/list_changed`. Die Module eines Plugins erscheinen in der Modulliste wie eingebaute (mit „· Plugin *name*“),
inkl. Formular, Schaltern, Aktionen und Protokoll. Für kleine Erweiterungen ohne Build und Jar gibt es
[Skripte](#skripte--eigene-tools-zur-laufzeit).

### Plugin schreiben

`src/main/resources/plugin.yml`:

```yaml
name: jira                        # Pflicht, [a-z][a-z0-9-]*, eindeutig
version: 1.2.0                    # Pflicht
main: com.acme.jira.JiraPlugin    # Pflicht, erweitert DevToolsPlugin
api-version: 1                    # optional; höher als die App → Plugin wird abgewiesen (2: Datenbanken, Projekte; 3: Mail)
description: Tickets lesen und kommentieren
author: Team Tools                # oder authors: [a, b]
website: https://git.acme.de/jira-plugin
depend: [http-commons]            # Pflicht-Abhängigkeiten: werden vorher geladen, ihre Klassen sind sichtbar
softdepend: [sonar-extras]        # optional: vorher geladen, falls vorhanden
libraries:                        # Maven-Koordinaten, beim Laden samt transitiver Abhängigkeiten aufgelöst
  - com.squareup.okhttp3:okhttp:4.12.0
```

Jedes Plugin hat einen **eigenen Spring-Kontext** – Code wie in einer Spring-Anwendung:

```java
public class JiraPlugin extends DevToolsPlugin {          // ist selbst Bean und @Configuration
    @Bean
    JiraClient jiraClient(@Value("${jira.timeout:30}") int timeout) { return new JiraClient(timeout); }
}

@Component                                                  // ToolModule-Beans werden automatisch Module
class JiraModule implements ToolModule {
    private final JiraClient client;
    private final SettingsStore settings;                   // Bean der App

    JiraModule(JiraClient client, SettingsStore settings, PluginContext plugin) { … }

    @PostConstruct void connect() { … }
    @PreDestroy void close() { … }

    public String id() { return "jira"; }                   // → Tools jira_*
    public List<ToolCallback> createTools(ModuleConfig c) { return ToolBeans.callbacks(new JiraTools(client)); }
    …
}
```

* **Scan:** Paket der Hauptklasse samt Unterpaketen, nur im Plugin-Jar (nicht in `libraries` oder der App). Ein
  `@ComponentScan` auf der Hauptklasse ersetzt das; `@Import`, `@Configuration`, `@Bean` wirken wie gewohnt.
* **Injizierbar:** alle eigenen Beans, `PluginContext`, `PluginDescriptor` und die Beans der App (`SettingsStore`,
  `ToolRegistry`, `JavaEnvironmentProvider`, `SkillService` …). Die App-Beans sind Implementierung, nicht Teil der
  Plugin-API – wer sie nutzt, kompiliert gegen das App-Jar und muss bei App-Updates mit Änderungen rechnen. `@Value` sieht die Properties der App. Eltern ist die
  BeanFactory der App, nicht ihr Kontext: Plugin-Beans sind für die App unsichtbar, Ereignisse des Plugin-Kontexts
  erreichen sie nicht.
* **Ohne Spring:** geht weiter wie bei Bukkit – `registerModule(new JiraModule(dataFolder()))` in `onEnable()`.
  Ein Modul, das `@Component` ist *und* per `registerModule` gemeldet wird, zählt einmal.
* **Fehler** beim Aufbau (fehlende Bean, Exception in `@PostConstruct`) lassen nur dieses Plugin scheitern; die
  Meldung von Spring steht im Tab **Plugins**.

Build – Plugins kompilieren nur gegen die **Plugin-API** (`plugin-api`, Maven `systems.grebe:devtools-mcp-plugin-api`).
Sie enthält, was ein Plugin braucht, und reicht Spring AI (`@Tool`, `ToolCallback`), Spring-Context und
`jakarta.annotation` zum Kompilieren durch:

| Bereich | Typen |
|---|---|
| Plugin | `DevToolsPlugin`, `PluginContext`, `PluginDescriptor`, `PluginApi` |
| Module | `ToolModule`, `ModuleAction`, `ConnectionTestResult`, `ToolScope`, `ConfigField`, `ConfigGroup`, `FieldType`, `ModuleConfig` |
| Tools | `ToolBeans` (Callbacks mit Hinweisen), `@ToolHints`, `ToolProgress` (Fortschritt an den Client), `DelegatingToolCallback` |
| Provider | `ServiceProvider` und die SPIs `TicketProvider`/`TicketSystem`/`ProviderSettings`/`HttpJson`, `ChatProvider`/`ChatSystem`/`ChatSettings`/`ChatVault`, `GitServerProvider`/`GitServer`, `CiProvider`/`CiSystem`, `IdeProvider`/`Ide` (ab `api-version: 4`), `ContainerRuntimeProvider`/`RuntimeSettings` (die Laufzeit `ContainerRuntime` kommt aus Container4J, Paket `systems.grebe.container4j`) |
| Datenbanken | `DatabaseConnectionProvider`, `DatabaseConnectionInfo` (Verbindungen des JDBC-Moduls, ab `api-version: 2`) |
| Projekte | `ProjectProvider`, `ProjectDirectory` (freigegebene Projektverzeichnisse, ab `api-version: 2`) |
| Mail | `MailAccountProvider`, `MailAccountInfo`, `MailFolderInfo`, `MailSummary`, `MailMessage`, `MailAttachment(Info)`, `MailQuery`, `MailDraft`, `MailSend`, `NewMail` (Konten des Mail-Moduls, ab `api-version: 3`) |
 Die App stellt all das zur Laufzeit bereit, ins Jar
gehört nur der eigene Code. Die Pakete sind dieselben wie vorher im App-Jar: bereits gebaute Plugins laufen unverändert
– außer Container-Laufzeiten: `ContainerRuntime` und `CliContainerRuntime` liegen seit der Auslagerung nach Container4J
in `systems.grebe.container4j` bzw. `systems.grebe.container4j.cli`; solche Plugins einmal neu bauen.

Die Plugin-API hängt an `systems.grebe:container4j` – lokal beide veröffentlichen:

```bash
./gradlew :container4j:publishToMavenLocal :plugin-api:publishToMavenLocal   # oder in ein eigenes Repository:
./gradlew :plugin-api:publish -PpluginApiRepository=https://nexus.acme.de/repository/maven-releases \
    -PpluginApiRepositoryUser=… -PpluginApiRepositoryPassword=…
```

```kotlin
dependencies {
    compileOnly("systems.grebe:devtools-mcp-plugin-api:0.1.0-SNAPSHOT")
}
```

Maven: dieselbe Koordinate mit `<scope>provided</scope>`. Das POM nennt feste Versionen (keine BOM nötig).

* **Lebenszyklus:** Kontext aufbauen (`@PostConstruct`) → `onLoad()` → `ToolModule`-Beans aufnehmen → `onEnable()`;
  beim Abschalten, Entfernen, Aktualisieren und Beenden `onDisable()` → Module entfernen → Kontext schließen
  (`@PreDestroy`) → ClassLoader freigeben (Spring-Caches werden geleert; ein Test prüft, dass er per GC verschwindet).
  Eine Exception lässt nur dieses Plugin scheitern (Status „Fehler“ mit Meldung im Tab), der Rest läuft weiter.
  Plugins, die per `depend` auf ein abgeschaltetes Plugin zeigen, werden mit abgeschaltet.
* **`PluginContext`** (`context()`): `registerModule`, `dataFolder()` (`plugins/<name>/`, bleibt beim Entfernen
  erhalten), `logger()` (`plugin.<name>`), `plugin(name)` (andere aktive Plugins), `apiVersion()`.
* **ClassLoader:** je Plugin ein eigener; Reihenfolge *App → Plugin → depend/softdepend*. App-Bibliotheken (Spring AI,
  Jackson, SLF4J …) gibt es damit genau einmal in der Version der App, eigene `libraries` nur für Klassen, die die App
  nicht mitbringt. Bei jedem Aufruf in Plugin-Code (Tools, Formular, Aktionen, Verbindungstest, Provider und die von
  ihnen erzeugten Systeme) ist der Thread-Context-ClassLoader der des Plugins – `ServiceLoader` und Jackson finden die
  Plugin-Klassen.
* **Modul-IDs** sind app-weit eindeutig (2–32 Kleinbuchstaben/Ziffern); eingebaute IDs sind gesperrt. Einstellungen
  und Schalter eines Plugin-Moduls liegen wie bei eingebauten in `settings.json` und überleben Updates.
* **Provider:** Ein Plugin kann Ticket-Systeme, Chat-Systeme, Git-Server und Container-Laufzeiten beisteuern – wie
  eingebaute über eine Zeile in `META-INF/services/<SPI>` (z.B.
  `META-INF/services/systems.grebe.devtools.mcp.modules.ticket.spi.TicketProvider`). Sie erscheinen im jeweiligen
  Modul (Formular, `provider`-Parameter), sobald das Plugin aktiv ist, und verschwinden mit ihm; der Tab **Plugins**
  zeigt sie unter „Provider“. Eine ID, die ein eingebauter Provider belegt, wird ignoriert. Provider und die Objekte,
  die sie liefern (`TicketSystem`, `ChatSystem`, `GitServer`, `ContainerRuntime`), sind in eine Hülle
  (`core/ContextLoaderProxy`) gesetzt, die den ClassLoader des Plugins setzt; `instanceof AutoCloseable` und
  Exceptions bleiben erhalten.
* **Datenbanken:** Statt eigener Zugangsdaten nutzen Plugins die Verbindungen des Moduls „Datenbanken (JDBC)“ über
  die Bean `DatabaseConnectionProvider` (Plugin-API, `modules/jdbc/spi`, `api-version: 2`):
  `connections()` listet Name, maskierte URL, Benutzer, Beschreibung, Produkt und ob Lesen erlaubt ist – nie
  Passwörter; `read(name, con -> …)` leiht eine Verbindung aus dem Pool des Moduls, schreibgeschützt in einer
  Transaktion, die immer zurückgerollt wird. Es gelten Treiber, Timeouts und Freigaben des Moduls: Lesen braucht den
  Schalter „Datensätze lesen“, das Recht auf `jdbc_query` und eine Verbindung, deren Deckel Lesen erlaubt; ob das
  Modul selbst aktiv ist, spielt keine Rolle. Injiziert als `ObjectProvider<DatabaseConnectionProvider>` bleibt das
  Plugin auch ohne die Bean (Tests) lauffähig.
* **Projekte:** Die Bean `ProjectProvider` (Plugin-API, `project/spi`, `api-version: 2`) liefert die freigegebenen
  Projektverzeichnisse – die Verzeichnislisten von Git, Build, Code-Graph und Pull Requests in ihrer wirksamen Form,
  also inklusive Backend-Projekten und „Freigaben“ – gefiltert über einen `marker` (z.B. „ist ein Gradle-Build“).
  `resolve(nameOrPath, marker)` löst einen Projektnamen oder Pfad auf, auch ein Unterverzeichnis wie das
  Arbeitsverzeichnis des Clients; bei aufgehobener Beschränkung auch Pfade außerhalb. `ProjectDirectory.writable()`
  sagt, ob das Plugin dort schreiben oder Code des Projekts (Gradle) ausführen darf.
* **Mail:** Die Bean `MailAccountProvider` (Plugin-API, `modules/mail/spi`, `api-version: 3`) gibt Plugins die Konten
  des Mail-Moduls – ohne eigene Zugangsdaten, auch für Exchange Online: `accounts()` (Name, Benutzer@Host, Anmeldung,
  freigegebene und überwachte Ordner – nie Passwörter oder Tokens), `folders`, `list(account, folder, MailQuery, limit)`,
  `read` (Text, HTML als Text, Anhangsliste; bleibt ungelesen), `attachment(…, index, maxBytes)` (Inhalt) und
  `onNewMail(listener)` – neue Mails der überwachten Ordner, im Thread der Überwachung mit dem ClassLoader des Plugins;
  das zurückgegebene `AutoCloseable` in `onDisable()` schließen. `mark`, `move`, `draft` und `send(account, MailSend)`
  gehen über dieselben Prüfungen wie die Tools – beim Senden fragt die App den Nutzer per Dialog. Es gelten Freigaben und Schalter des Moduls; Lesen braucht das Recht auf `mail_read`, Schreiben
  zusätzlich den Schalter und das Recht auf `mail_mark`/`mail_move`/`mail_draft`/`mail_send`. Ob das Modul aktiv ist, spielt fürs
  Lesen keine Rolle; neue Mails gibt es nur, solange es aktiv ist und Ordner überwacht.
* **Tools:** `ToolBeans.callbacks(…)` statt `ToolCallbacks.from(…)` übernimmt `@ToolHints` als MCP-Tool-Annotations,
  `ToolProgress.report(…)` meldet Zwischenstände an den Client – beides funktioniert in Plugin-Tools wie in eingebauten.
* **Instructions:** `instructions()` aktiver Plugin-Module stehen ab der nächsten Client-Session in den
  MCP-Instructions – ohne Neustart (siehe „Instructions für das LLM“). Die Tools sind sofort in `tools/list`.
* **Sicherheit:** Plugins laufen im Prozess der App mit denselben Rechten – kein Sandboxing. Nur Plugins aus
  vertrauenswürdigen Quellen installieren; der Store prüft Prüfsummen, die App zusätzlich die Signatur (unten).

### Signatur (`plugin.jwt`)

Plugins können signiert werden: `plugin.jwt` neben der `plugin.yml` ist ein JWS mit den Claims `name`, `version`,
`author`, `iat` (Signierdatum) und `sha256` (Prüfsumme des Jar-Inhalts). Signiert wird mit einem EC- (ES256/384/512)
oder RSA-Schlüssel (RS256):

```bash
openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out plugin-signing.pem    # privat, PKCS#8
openssl pkey -in plugin-signing.pem -pubout -out plugin-signing.pub.pem                   # öffentlich
java -jar devtools-mcp.jar sign-plugin --key plugin-signing.pem [--author "Team Tools"] build/libs/jira-plugin.jar
```

Name und Version kommen aus der `plugin.yml` im Jar, der Autor ohne `--author` ebenfalls; erneutes Signieren ersetzt
das Token. Die öffentlichen Schlüssel trägt man im Tab **Plugins → Signaturen** ein (`settings.json`,
`plugins.trustedKeys`). Beim Laden prüft die App:

| Ergebnis | Anzeige | Warnung im Log und unter „Installiert“ |
|---|---|---|
| keine `plugin.jwt` | „nicht signiert“ | – (noch nicht Pflicht) |
| Signatur eines eingetragenen Schlüssels | „gültig · Autor · Datum“ | – |
| kein Schlüssel eingetragen | „signiert, nicht geprüft“ | – |
| von keinem eingetragenen Schlüssel | „Schlüssel nicht vertrauenswürdig“ | ja |
| kein lesbares JWS (auch `alg: none`) oder `name`/`version` fehlt | „ungültig“ | ja |
| Jar-Inhalt ≠ `sha256` im Token | „Inhalt nach dem Signieren verändert“ | ja |
| Token ohne `sha256` | wie oben | ja: „Signatur ohne Prüfsumme …“ |
| `name` oder `version` im Token ≠ `plugin.yml` | wie oben | ja: „Signatur passt nicht zum Plugin …“ |

`sha256` ist die SHA-256-Prüfsumme über alle Dateien des Jars außer `plugin.jwt`, sortiert nach Name (je Eintrag Name,
Null-Byte, Länge, Inhalt) – Zeitstempel, Kompression und Reihenfolge im Zip zählen nicht. Ein Token lässt sich damit
nicht in ein anderes Jar übertragen. Geladen wird das Plugin in allen Fällen; Warnungen blockieren nichts.

### Plugin-Store (Maven)

Der Store lädt Plugins als gewöhnliche Jar-Artefakte aus Maven-Repositories – per Maven Resolver, derselben Bibliothek
wie in Maven selbst: Versionen aus `maven-metadata.xml`, Prüfsummen (Abbruch bei Abweichung), Basic-Auth, Proxy aus den
JVM-Einstellungen, `file:`-Repositories. Heruntergeladenes landet in `plugins/.repository`, nicht in `~/.m2`.

* **Repositories** (Tab *Repositories*): voreingestellt Maven Central; eigene (Nexus, Artifactory, Bitbucket/GitLab
  Packages, `file:`-Ordner) mit ID, URL, optional Benutzer und Passwort/Token (AES-GCM verschlüsselt in
  `settings.json`, Feld leer lassen = unverändert), SNAPSHOT-Freigabe und Katalog. Reihenfolge = Suchreihenfolge,
  *Testen* prüft Erreichbarkeit und Katalog.
* **Katalog** (optional, je Repository): ein YAML-Artefakt mit Extension `yml`, deployt wie jedes andere, z.B.
  `mvn deploy:deploy-file -DgroupId=com.acme -DartifactId=devtools-plugins -Dversion=3 -Dpackaging=yml -Dfile=catalog.yml …`.
  Der Store liest immer die neueste Version.

  ```yaml
  plugins:
    - coordinates: com.acme.devtools:jira-plugin   # groupId:artifactId
      name: Jira
      description: Tickets lesen und kommentieren
      author: Team Tools
      tags: [ticket, atlassian]
  ```
* **Store** (Tab *Store*): *Katalog laden* → suchen → Version wählen → *Installieren*. Ohne Katalog direkt über
  `groupId:artifactId[:version]` (ohne Version: neueste). *Nach Updates suchen* vergleicht über den Store installierte
  Plugins mit der neuesten Version (Maven-Versionsvergleich, `1.10.0` > `1.9.0`); *Aktualisieren* tauscht sie ohne
  Neustart. Plugins aus Dateien (*Jar installieren…* oder in den Ordner kopiert und *Neu laden*) haben keine Quelle
  und werden nicht auf Updates geprüft.

## Architektur

```
desktop/
  DevToolsMcpApplication ── main() → JavaFX (oder sign-plugin, channel); Backend-Paket nur über remote/EmbeddedBackend
  fx/FxApp                ── init(): Spring-Kontext starten · start(): Fenster + Tray · stop(): Kontext schließen
  core/ToolModule         ── Erweiterungspunkt (SPI) – liegt in plugin-api, ebenso ModuleConfig, ConfigField …
  core/ToolRegistry       ── Module ⇄ McpSyncServer (addTool/removeTool zur Laufzeit, notifyToolsListChanged)
  core/SettingsResolver   ── wirksame Einstellungen lesen/speichern (Backend, vorher settings.json)
  core/ManagedToolCallback── Präfix, Protokollierung, Klartext-Ergebnisse
  config/SettingsStore    ── settings.json (App-Einstellungen), SecretCipher (AES-GCM)
  server/BearerTokenFilter── optionaler Token-Schutz für /mcp
  core/ChannelEvents      ── Ereignisse an laufende Sitzungen; server/ChannelEventsController: GET /mcp/channel/events (SSE)
  channel/ChannelBridge   ── `java -jar … stdio`: stdio-Proxy zur App (Tools + Claude-Code-Channel), `… channel`: nur
                             Benachrichtigungen
  channel/BridgeJar       ── Kopie des laufenden Jars unter ~/.devtools-mcp/devtools-mcp.jar (fester Pfad für den Proxy)
  modules/mail/           ── IMAP: MailTools/MailWriteTools, MailWatcher (IDLE/Abfrage, Meldungen), MailCommand, MailState,
                             MailSender (SMTP), MailOAuth (Exchange Online), MailAccountService (SPI für Plugins)
  remote/                 ── EmbeddedBackend + EmbeddedAccounts (erstes Konto), BackendConnection (Anmeldung,
                             GraphQL-Client, Subscriptions, Cache),
                             BackendSettingsResolver, BackendSkills, BackendMemories, BackendScripts, ScriptCacheFile
  modules/{git,sonar,build,graph,skills,memories,…} ── skills/RecallHints: Hinweise auf Skills und Memories
  modules/scripts/        ── Skripte: ScriptManager (Abgleich mit dem Backend, Registrierung zur Laufzeit),
                             ScriptCompiler + DevToolsScript (Groovy-DSL), JavaScriptCompiler + JavaClasspath (javac),
                             GherkinScriptCompiler + GherkinSteps + ScenarioRun (Gherkin, Tools über
                             RegistryToolCaller), ScriptToolModule/ScriptToolCallback, ScriptsModule
  plugin/PluginManager    ── Plugin-Ordner, plugin.yml (PluginDescriptorReader), ClassLoader je Plugin, Lebenszyklus,
                             depend-Reihenfolge
  plugin/PluginSignature  ── plugin.jwt prüfen (PluginKeys: PEM), PluginSigner: signieren (sign-plugin)
  plugin/store/           ── Plugin-Store: Maven Resolver, Repositories, Katalog, Updates
  ui/                     ── MainView, ModuleDetailPane, ConfigForm, InvocationLogView, PluginsView, BackendView, Dialoge
backend/
  backend/BackendConfig   ── Einstieg (Component-Scan des Backends)
  backend/BackendGraphQlController, GraphQlAuth, GraphQlErrors, ChangeBus ── GraphQL-API, Token, Fehler, Subscriptions
  backend/api/            ── API-Versionen: ApiSchemas (Schema je Version), ApiConfig + VersionedGraphQl (Pfade, Auswahl)
  backend/{account,profile,project,catalog,skills,memories,scripts} ── Benutzer + Tokens, Profile + Ebenen, Projekte,
                             Katalog, Skills, Memories, Skripte (Ablage + Syntaxprüfung ohne Ausführung,
                             GherkinScripts liest Gherkin auch für die Desktop-App)
server/
  DevToolsServerApplication ── Spring Boot (Jetty) · WildFlyInitializer (WAR)
  server/SecurityConfig, web/ ── Web-Login und Vaadin-Web-UI
shared/
  api/                    ── Datenklassen der GraphQL-API, ApiVersions (Protokollversion, Pfade, Aushandeln)
  config/ModuleSettings, profile/Overrides, modules/{skills,memories,scripts}/{…Backend,…Views}
plugin-api/
  core/                   ── ToolModule, ModuleAction, ConnectionTestResult, ToolScope, ConfigField, ConfigGroup,
                             FieldType, ModuleConfig, ToolBeans + ToolHints, ToolProgress, ServiceProvider
  modules/*/spi/          ── Provider-SPIs: ticket, chat, pr (Git-Server), container; jdbc, mail: Verbindungen und
                             Konten für Plugins
  project/spi/            ── ProjectProvider: freigegebene Projektverzeichnisse für Plugins
  plugin/                 ── DevToolsPlugin, PluginContext, PluginDescriptor, PluginApi
```

MCP-Server: Spring AI `spring-ai-starter-mcp-server-webflux` 2.0.1 (MCP Java SDK 2.0.0), Protokoll `STREAMABLE`.
