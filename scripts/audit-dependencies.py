"""Read-only OSV audit and runtime CycloneDX inventory; sends package coordinates only."""
import argparse
import json
import re
import sys
from datetime import date
import urllib.error
import urllib.request
from pathlib import Path


def components(tree):
    yield tree
    for child in tree.get("children", []):
        yield from components(child)


def run():
    parser = argparse.ArgumentParser()
    parser.add_argument("--tree", type=Path, default=Path("backend/target/audit-dependency-tree.json"))
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--offline", action="store_true")
    parser.add_argument("--policy", type=Path)
    parser.add_argument("--python-inventory", type=Path)
    options = parser.parse_args()
    options.output.mkdir(parents=True, exist_ok=True)
    packages = {}
    for node in components(json.loads(options.tree.read_text(encoding="utf-8"))):
        if node.get("groupId") == "bo.edu.uagrm":
            continue
        name = node["groupId"] + ":" + node["artifactId"]
        packages[("Maven", name, node["version"])] = "pkg:maven/" + node["groupId"] + "/" + node["artifactId"] + "@" + node["version"]
    for line in Path("ai-service/requirements.txt").read_text().splitlines():
        match = re.fullmatch(r"([A-Za-z0-9_-]+)(?:\[[^]]+\])?==([^\s]+)", line.strip())
        if match:
            name, version = match.groups()
            packages[("PyPI", name, version)] = "pkg:pypi/" + name.lower().replace("_", "-") + "@" + version
    if options.python_inventory:
        for component in json.loads(options.python_inventory.read_text(encoding="utf-8")):
            name,version=component["name"],component["version"]
            packages[("PyPI",name,version)]="pkg:pypi/"+name.lower().replace("_","-")+"@"+version
    exceptions={}
    if options.policy:
        for exception in json.loads(options.policy.read_text(encoding="utf-8"))["exceptions"]:
            if date.fromisoformat(exception["expires"])<date.today() or not Path(exception["evidence"]).is_file():
                raise ValueError("Dependency exception expired or evidence is missing")
            if not exception.get("reason") or not exception.get("reference"):
                raise ValueError("Dependency exceptions require a rationale and a reference")
            exceptions[(exception["ecosystem"],exception["name"],exception["version"],exception["id"])]=exception
    coordinates = sorted(packages)
    sbom = {"bomFormat": "CycloneDX", "specVersion": "1.6", "version": 1,
            "metadata": {"properties": [{"name": "audit:coverage", "value": "Maven runtime transitive tree; Python " + ("resolved installed inventory" if options.python_inventory else "pinned direct requirements only") + "; npm audited separately"}]},
            "components": [{"type": "library", "name": name, "version": version, "purl": packages[(ecosystem, name, version)]}
                           for ecosystem, name, version in coordinates]}
    (options.output / "runtime-sbom.cdx.json").write_text(json.dumps(sbom, indent=2), encoding="utf-8")
    if options.offline:
        print(json.dumps({"components": len(coordinates), "osv": "not-requested"}))
        return 0
    payload = {"queries": [{"package": {"ecosystem": ecosystem, "name": name}, "version": version}
                           for ecosystem, name, version in coordinates]}
    request = urllib.request.Request("https://api.osv.dev/v1/querybatch", data=json.dumps(payload).encode(),
                                     headers={"Content-Type": "application/json", "User-Agent": "AcademicCredentialDependencyAudit/1"})
    try:
        with urllib.request.urlopen(request, timeout=45) as response:
            result = json.load(response)
        if len(result.get("results", [])) != len(coordinates):
            raise ValueError("Incomplete advisory response")
        affected = [{"ecosystem": item[0], "name": item[1], "version": item[2],
                     "advisories": [v["id"] for v in row.get("vulns", [])]}
                    for item, row in zip(coordinates, result["results"]) if row.get("vulns")]
        accepted=[];unresolved=[]
        for item in affected:
            remaining=[]
            for identity in item["advisories"]:
                exception=exceptions.get((item["ecosystem"],item["name"],item["version"],identity))
                if exception:accepted.append({"name":item["name"],"id":identity,"reason":exception["reason"],"expires":exception["expires"]})
                else:remaining.append(identity)
            if remaining:unresolved.append({**item,"advisories":remaining})
        report = {"status": "completed", "components": len(coordinates), "affected": affected,
                  "unresolved":unresolved,"conditionalExceptions":accepted,
                  "coverage": "Maven runtime transitives; Python resolved inventory if supplied, otherwise direct requirements only; package advisories are not proof of exploitability"}
        (options.output / "osv-runtime.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
        print(json.dumps(report))
        return 1 if unresolved else 0
    except (urllib.error.URLError, OSError, ValueError):
        (options.output / "osv-runtime.json").write_text(json.dumps({"status": "unavailable", "components": len(coordinates)}), encoding="utf-8")
        print("OSV unavailable: the dependency audit is incomplete", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(run())
