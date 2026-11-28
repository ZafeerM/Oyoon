# Contributor logs

Every team member has one log file here, named after their first name in lowercase:

| Person | Log |
|---|---|
| Zafeer Mahmood | [zafeer.md](zafeer.md) |
| Muhammad Kumail | [kumail.md](kumail.md) |
| Muhammad Saad Qazi | [saad.md](saad.md) |

A new team member creates `<first name>.md` from the template below, then adds a row to this table.

## The rule

**Every pull request adds one entry to its author's log, in the same pull request.** If an AI agent
did the work, the entry goes in the log of the person who ran the agent. AI tools never get a log
of their own.

Newest entry at the top. One entry per pull request (or per direct commit, if there was no PR).

## Template

```markdown
# <Full name>: contribution log

Role: <Android / Core / Backend / QA>

## YYYY-MM-DD: <short title> (<ticket ID, e.g. S3-CORE-1>)

- PR: #<number> (branch `<branch-name>`)
- Changed: <what changed, in one to three bullets, naming the main files or modules>
- Checked: <what you ran, e.g. `./gradlew checkCode`, `pytest`, tested on <phone>>
- Notes: <anything left to do, or a decision you recorded in docs/decisions.md>
```
