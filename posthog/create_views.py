"""Creates (or updates) the dashboard's three stored copies in a PostHog project and has PostHog refresh them every
15 minutes. Safe to run again: a copy that exists with the same text is left as it is.

    POSTHOG_HOST=https://us.posthog.com POSTHOG_PROJECT_ID=<id> POSTHOG_PERSONAL_API_KEY=<key> python create_views.py
    ... python create_views.py --check      only report what exists, change nothing

The key needs the scopes "Query: Read" and "Data warehouse view: Write" (warehouse_view:write) on that project. It is
used for this setup only; the dashboard keeps its own "Query: Read" key. Standard library only (Python 3.9+).
"""
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
NAMES = ("lnp_backend_events", "lnp_screen_events", "lnp_event_ids")
FREQUENCY = "15min"


def api(method, path, body=None):
    host = os.environ.get("POSTHOG_HOST", "https://us.posthog.com").rstrip("/")
    req = urllib.request.Request(f"{host}/api/projects/{os.environ['POSTHOG_PROJECT_ID']}/{path}", method=method,
                                 data=json.dumps(body).encode() if body is not None else None,
                                 headers={"Authorization": "Bearer " + os.environ["POSTHOG_PERSONAL_API_KEY"],
                                          "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=120) as r:
            return r.status, json.loads(r.read() or b"{}")
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read() or b"{}")


def existing():
    found, path = {}, "warehouse_saved_queries/?limit=100"
    while path:
        code, page = api("GET", path)
        if code != 200:
            sys.exit(f"cannot list the project's views (HTTP {code}): {page.get('detail', page)}")
        for v in page.get("results", []):
            if v.get("name") in NAMES and not v.get("deleted"):
                code, full = api("GET", f"warehouse_saved_queries/{v['id']}/")  # the list leaves out the full text
                found[v["name"]] = full if code == 200 else v
        nxt = page.get("next")
        path = nxt.split(f"/api/projects/{os.environ['POSTHOG_PROJECT_ID']}/", 1)[1] if nxt else None
    return found


def view_text(name):
    """The file's query on one line, without its comments."""
    text = open(os.path.join(HERE, name + ".sql"), encoding="utf-8").read()
    text = re.sub(r"\s+", " ", re.sub(r"--.*", "", text)).strip()
    return text.replace("( ", "(").replace(" )", ")")


def main():
    check = "--check" in sys.argv
    for k in ("POSTHOG_PROJECT_ID", "POSTHOG_PERSONAL_API_KEY"):
        if not os.environ.get(k):
            sys.exit(f"{k} is not set")
    have = existing()
    ok = True
    for name in NAMES:
        sql = view_text(name)
        v = have.get(name)
        same = v is not None and (v.get("query") or {}).get("query", "").strip() == sql
        state = (f"{name}: " + ("missing" if v is None else "text differs" if not same else "up to date")
                 + ("" if v is None else f", materialized={v.get('is_materialized')}, every {v.get('sync_frequency')}, "
                                         f"last run {v.get('last_run_at')} ({v.get('status')})"))
        print(state)
        if check:
            ok &= same and bool(v.get("is_materialized")) and v.get("sync_frequency") == FREQUENCY
            continue
        if v is None:
            code, v = api("POST", "warehouse_saved_queries/", {"name": name, "query": {"kind": "HogQLQuery", "query": sql}})
            if code >= 300:
                sys.exit(f"  create failed (HTTP {code}): {v.get('detail', v)}")
            print("  created")
        elif not same:
            code, v = api("PATCH", f"warehouse_saved_queries/{v['id']}/", {"query": {"kind": "HogQLQuery", "query": sql},
                                                                          "edited_history_id": v.get("latest_history_id")})
            if code >= 300:
                sys.exit(f"  update failed (HTTP {code}): {v.get('detail', v)}")
            print("  text updated")
        if not v.get("is_materialized") or v.get("sync_frequency") != FREQUENCY:
            code, r = api("POST", f"warehouse_saved_queries/{v['id']}/materialize/", {"sync_frequency": FREQUENCY})
            if code >= 300:
                code, r = api("PATCH", f"warehouse_saved_queries/{v['id']}/", {"sync_frequency": FREQUENCY})
            if code >= 300:
                sys.exit(f"  could not set the {FREQUENCY} refresh (HTTP {code}): {r.get('detail', r)}")
            print(f"  refreshed by PostHog every {FREQUENCY}")
    if check:
        sys.exit(0 if ok else 1)
    # Wait for the first refresh so the dashboard finds data when it starts.
    for _ in range(60):
        have = existing()
        if all(have.get(n, {}).get("status") == "Completed" for n in NAMES):
            print("all three copies are filled")
            return
        time.sleep(10)
    print("not all copies finished their first refresh yet; run with --check later")


if __name__ == "__main__":
    main()
