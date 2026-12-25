#!/usr/bin/env python3
"""Parse les logs Hadoop MapReduce générés par my_run_pipeline.sh.

Extrait les durées d'exécution, les compteurs d'E/S Map/Reduce et les
compteurs métier des 6 jobs du pipeline PLE, puis génère :
- un résumé Markdown (stdout et optionnellement --markdown <path>),
- un CSV détaillé (--csv <path>),
- un graphique Matplotlib à deux panneaux (--plot <path.png>).
"""

import argparse
import csv
import glob
import os
import re
import sys
from datetime import datetime

LOG_NAME_RE = re.compile(
    r"^run_(?P<dataset>[^_]+)_k(?P<sizes>[^_]+)_(?P<ts>\d{8}_\d{6})\.log$"
)
TS_RE = re.compile(r"^(\d{2}/\d{2}/\d{2} \d{2}:\d{2}:\d{2}) ")
SUBMITTED_RE = re.compile(r"Submitted application application_(\d+_\d+)")
COMPLETED_RE = re.compile(r"Job (job_\d+_\d+) completed successfully")
COUNTERS_HDR_RE = re.compile(r"Counters:\s*\d+\s*$")
KV_RE = re.compile(r"^\t\t([^=]+)=(-?\d+)\s*$")
GROUP_RE = re.compile(r"^\t([^\t].*?)\s*$")

DATASET_ORDER = {
    "100K": 0,
    "200K": 1,
    "500K": 2,
    "1M": 3,
    "10M": 4,
    "full": 5,
}

JOB_ORDER = [
    "clean-normalize",
    "clean-dedup-games",
    "clean-final-dedup",
    "graph-nodes",
    "graph-edges",
    "stats",
]

CSV_FIELDS = [
    "dataset",
    "sizes",
    "run_ts",
    "log_file",
    "job_name",
    "job_id",
    "wall_s",
    "maps",
    "reduces",
    "hdfs_read",
    "hdfs_written",
    "map_in",
    "map_out",
    "map_out_bytes",
    "combine_in",
    "combine_out",
    "reduce_in",
    "reduce_out",
    "shuffle_bytes",
    "cpu_ms",
    "map_time_ms",
    "reduce_time_ms",
    "raw_lines",
    "invalid_record",
    "exact_duplicates",
    "game_duplicates",
    "clean_records",
    "node_emissions",
    "edge_emissions",
    "stats_rows",
    "missing_node",
]


def parse_timestamp(line):
    match = TS_RE.match(line)
    if not match:
        return None
    try:
        return datetime.strptime(match.group(1), "%y/%m/%d %H:%M:%S")
    except ValueError:
        return None


def get_counter(counters, group_suffix, key, default=0):
    for (group, name), value in counters.items():
        if name == key and (group == group_suffix or group.endswith(group_suffix)):
            return value
    return default


def identify_job_name(counters, cleaning_seen):
    has_cleaning = any(g.endswith("CleaningJob$Counters") for g, _ in counters)
    has_graph = any(g.endswith("GraphJob$Counters") for g, _ in counters)
    has_stats = any(g.endswith("StatsJob$Counters") for g, _ in counters)

    if has_cleaning:
        if any(name == "RAW_LINES" for g, name in counters if g.endswith("CleaningJob$Counters")):
            return "clean-normalize", cleaning_seen
        cleaning_seen += 1
        if cleaning_seen == 1:
            return "clean-dedup-games", cleaning_seen
        return "clean-final-dedup", cleaning_seen
    if has_graph:
        if any(name == "NODE_EMISSIONS" for g, name in counters if g.endswith("GraphJob$Counters")):
            return "graph-nodes", cleaning_seen
        if any(name == "EDGE_EMISSIONS" for g, name in counters if g.endswith("GraphJob$Counters")):
            return "graph-edges", cleaning_seen
    if has_stats:
        return "stats", cleaning_seen
    return None, cleaning_seen


def extract_job_metrics(job_name, job_id, wall_s, counters):
    return {
        "job_name": job_name,
        "job_id": job_id,
        "wall_s": wall_s,
        "maps": get_counter(counters, "Job Counters", "Launched map tasks"),
        "reduces": get_counter(counters, "Job Counters", "Launched reduce tasks"),
        "hdfs_read": get_counter(counters, "File System Counters", "HDFS: Number of bytes read"),
        "hdfs_written": get_counter(counters, "File System Counters", "HDFS: Number of bytes written"),
        "map_in": get_counter(counters, "Map-Reduce Framework", "Map input records"),
        "map_out": get_counter(counters, "Map-Reduce Framework", "Map output records"),
        "map_out_bytes": get_counter(counters, "Map-Reduce Framework", "Map output bytes"),
        "combine_in": get_counter(counters, "Map-Reduce Framework", "Combine input records"),
        "combine_out": get_counter(counters, "Map-Reduce Framework", "Combine output records"),
        "reduce_in": get_counter(counters, "Map-Reduce Framework", "Reduce input records"),
        "reduce_out": get_counter(counters, "Map-Reduce Framework", "Reduce output records"),
        "shuffle_bytes": get_counter(counters, "Map-Reduce Framework", "Reduce shuffle bytes"),
        "cpu_ms": get_counter(counters, "Map-Reduce Framework", "CPU time spent (ms)"),
        "map_time_ms": get_counter(counters, "Job Counters", "Total time spent by all map tasks (ms)"),
        "reduce_time_ms": get_counter(counters, "Job Counters", "Total time spent by all reduce tasks (ms)"),
        "raw_lines": get_counter(counters, "CleaningJob$Counters", "RAW_LINES"),
        "invalid_record": get_counter(counters, "CleaningJob$Counters", "INVALID_RECORD"),
        "exact_duplicates": get_counter(counters, "CleaningJob$Counters", "EXACT_DUPLICATES"),
        "game_duplicates": get_counter(counters, "CleaningJob$Counters", "GAME_DUPLICATES"),
        "clean_records": get_counter(counters, "CleaningJob$Counters", "CLEAN_RECORDS"),
        "node_emissions": get_counter(counters, "GraphJob$Counters", "NODE_EMISSIONS"),
        "edge_emissions": get_counter(counters, "GraphJob$Counters", "EDGE_EMISSIONS"),
        "stats_rows": get_counter(counters, "StatsJob$Counters", "STATS_ROWS"),
        "missing_node": get_counter(counters, "StatsJob$Counters", "MISSING_NODE"),
    }


def parse_log(path):
    filename = os.path.basename(path)
    name_match = LOG_NAME_RE.match(filename)
    if name_match:
        dataset = name_match.group("dataset")
        sizes = name_match.group("sizes")
        run_ts = name_match.group("ts")
    else:
        dataset = os.path.splitext(filename)[0]
        sizes = "?"
        run_ts = ""

    submitted = {}
    completed = {}
    first_ts = None
    last_ts = None
    jobs = {}
    cleaning_seen = 0

    with open(path, encoding="utf-8", errors="replace") as handle:
        lines = handle.readlines()

    idx = 0
    total_lines = len(lines)
    while idx < total_lines:
        line = lines[idx]
        ts = parse_timestamp(line)
        if ts is not None:
            if first_ts is None:
                first_ts = ts
            last_ts = ts

        sub_match = SUBMITTED_RE.search(line)
        if sub_match and ts is not None:
            job_id = "job_" + sub_match.group(1)
            submitted[job_id] = ts

        comp_match = COMPLETED_RE.search(line)
        if comp_match:
            job_id = comp_match.group(1)
            if ts is not None:
                completed[job_id] = ts
            # Cherche le bloc Counters juste après
            look = idx + 1
            while look < total_lines and look <= idx + 5:
                if COUNTERS_HDR_RE.search(lines[look]):
                    counters = {}
                    current_group = None
                    cur = look + 1
                    while cur < total_lines:
                        cline = lines[cur]
                        kv_match = KV_RE.match(cline)
                        if kv_match and current_group is not None:
                            counters[(current_group, kv_match.group(1).strip())] = int(kv_match.group(2))
                            cur += 1
                            continue
                        grp_match = GROUP_RE.match(cline)
                        if grp_match:
                            current_group = grp_match.group(1).strip()
                            cur += 1
                            continue
                        break
                    job_name, cleaning_seen = identify_job_name(counters, cleaning_seen)
                    if job_name is None:
                        raise ValueError(
                            f"Impossible d'identifier le job {job_id} dans {path} "
                            f"(groupes: {sorted({g for g, _ in counters})})"
                        )
                    wall_s = 0.0
                    if job_id in submitted and job_id in completed:
                        wall_s = max(0.0, (completed[job_id] - submitted[job_id]).total_seconds())
                    jobs[job_name] = extract_job_metrics(job_name, job_id, wall_s, counters)
                    idx = cur - 1
                    break
                look += 1
        idx += 1

    if len(jobs) < len(JOB_ORDER) or not all(name in jobs for name in JOB_ORDER):
        return None

    total_wall_s = 0.0
    if first_ts is not None and last_ts is not None:
        total_wall_s = max(0.0, (last_ts - first_ts).total_seconds())

    return {
        "dataset": dataset,
        "sizes": sizes,
        "run_ts": run_ts,
        "log_file": filename,
        "total_wall_s": total_wall_s,
        "jobs": jobs,
    }


def collect_logs(targets):
    paths = []
    for target in targets:
        if os.path.isdir(target):
            paths.extend(sorted(glob.glob(os.path.join(target, "*.log"))))
        elif os.path.isfile(target):
            paths.append(target)
        else:
            expanded = sorted(glob.glob(target))
            paths.extend(p for p in expanded if os.path.isfile(p))
    return paths


def fmt_int(value):
    return f"{int(value):,}".replace(",", "\u202f")


def fmt_bytes(value):
    value = float(value)
    for unit in ("o", "Ko", "Mo", "Go", "To"):
        if value < 1024.0 or unit == "To":
            if unit == "o":
                return f"{int(value)} o"
            return f"{value:.2f} {unit}"
        value /= 1024.0
    return f"{value:.2f} To"


def dataset_sort_key(run):
    return (
        DATASET_ORDER.get(run["dataset"], 99),
        run["dataset"],
        run["sizes"],
        run["run_ts"],
    )


def summarize_run(run):
    jobs = run["jobs"]
    raw_lines = jobs["clean-normalize"]["raw_lines"]
    clean_records = jobs["clean-final-dedup"]["clean_records"]
    cpu_s = sum(j["cpu_ms"] for j in jobs.values()) / 1000.0
    hdfs_read = sum(j["hdfs_read"] for j in jobs.values())
    hdfs_written = sum(j["hdfs_written"] for j in jobs.values())
    shuffle_total = sum(j["shuffle_bytes"] for j in jobs.values())
    stats_rows = jobs["stats"]["stats_rows"]
    missing_node = jobs["stats"]["missing_node"]
    clean_wall_s = (
        jobs["clean-normalize"]["wall_s"]
        + jobs["clean-dedup-games"]["wall_s"]
        + jobs["clean-final-dedup"]["wall_s"]
    )
    graph_wall_s = max(jobs["graph-nodes"]["wall_s"], jobs["graph-edges"]["wall_s"])
    stats_wall_s = jobs["stats"]["wall_s"]
    return {
        "raw_lines": raw_lines,
        "clean_records": clean_records,
        "total_wall_s": run["total_wall_s"],
        "clean_wall_s": clean_wall_s,
        "graph_wall_s": graph_wall_s,
        "stats_wall_s": stats_wall_s,
        "cpu_s": cpu_s,
        "hdfs_read": hdfs_read,
        "hdfs_written": hdfs_written,
        "shuffle_total": shuffle_total,
        "stats_rows": stats_rows,
        "missing_node": missing_node,
    }


def render_markdown(runs):
    lines = []
    lines.append("## Synthèse multi-tailles")
    lines.append("")
    lines.append(
        "| Dataset | k | Lignes brutes | Parties propres | Durée totale (s) "
        "| Temps CPU cumulé (s) | HDFS lu | HDFS écrit | Shuffle total | STATS_ROWS | MISSING_NODE |"
    )
    lines.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|")
    for run in runs:
        s = summarize_run(run)
        lines.append(
            f"| `{run['dataset']}` | `{run['sizes']}` | {fmt_int(s['raw_lines'])} "
            f"| {fmt_int(s['clean_records'])} | {s['total_wall_s']:.0f} "
            f"| {s['cpu_s']:.1f} | {fmt_bytes(s['hdfs_read'])} "
            f"| {fmt_bytes(s['hdfs_written'])} | {fmt_bytes(s['shuffle_total'])} "
            f"| {fmt_int(s['stats_rows'])} | {fmt_int(s['missing_node'])} |"
        )

    lines.append("")
    lines.append("## Détail par job")
    for run in runs:
        lines.append("")
        lines.append(f"### `{run['dataset']}` (`k={run['sizes']}`, log `{run['log_file']}`)")
        lines.append("")
        lines.append(
            "| Job | Durée (s) | Maps | Reduces | HDFS lu | HDFS écrit "
            "| Map in | Map out | Combine in → out | Reduce out | Shuffle |"
        )
        lines.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|")
        for job_name in JOB_ORDER:
            j = run["jobs"][job_name]
            combine = (
                f"{fmt_int(j['combine_in'])} → {fmt_int(j['combine_out'])}"
                if j["combine_in"] > 0
                else "—"
            )
            lines.append(
                f"| `{job_name}` | {j['wall_s']:.0f} | {j['maps']} | {j['reduces']} "
                f"| {fmt_bytes(j['hdfs_read'])} | {fmt_bytes(j['hdfs_written'])} "
                f"| {fmt_int(j['map_in'])} | {fmt_int(j['map_out'])} "
                f"| {combine} | {fmt_int(j['reduce_out'])} | {fmt_bytes(j['shuffle_bytes'])} |"
            )
    return "\n".join(lines) + "\n"


def write_csv(runs, path):
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    with open(path, "w", newline="", encoding="utf-8") as handle:
        writer = csv.DictWriter(handle, fieldnames=CSV_FIELDS)
        writer.writeheader()
        for run in runs:
            for job_name in JOB_ORDER:
                j = run["jobs"][job_name]
                row = {
                    "dataset": run["dataset"],
                    "sizes": run["sizes"],
                    "run_ts": run["run_ts"],
                    "log_file": run["log_file"],
                }
                row.update(j)
                writer.writerow(row)


def write_plot(runs, path):
    try:
        import matplotlib
        matplotlib.use("Agg")
        import matplotlib.pyplot as plt
    except ImportError:
        print(
            "Matplotlib n'est pas installé ; graphique ignoré. "
            "Installez-le avec 'python3 -m pip install -r requirements.txt'.",
            file=sys.stderr,
        )
        return False

    summaries = [(run, summarize_run(run)) for run in runs]
    x_vals = [max(1, s["raw_lines"]) for _, s in summaries]
    labels = []
    for run, s in summaries:
        if run["dataset"] == "full":
            labels.append(f"{s['raw_lines'] / 1e6:.0f}M\n(full)")
        else:
            labels.append(run["dataset"])

    total_wall = [s["total_wall_s"] for _, s in summaries]
    clean_wall = [s["clean_wall_s"] for _, s in summaries]
    graph_wall = [s["graph_wall_s"] for _, s in summaries]
    stats_wall = [s["stats_wall_s"] for _, s in summaries]

    max_bytes = max(
        max(s["hdfs_read"], s["hdfs_written"], s["shuffle_total"]) for _, s in summaries
    )
    if max_bytes >= 1024 ** 3:
        scale, unit = 1024 ** 3, "Gio"
    else:
        scale, unit = 1024 ** 2, "Mio"

    hdfs_read = [s["hdfs_read"] / scale for _, s in summaries]
    hdfs_written = [s["hdfs_written"] / scale for _, s in summaries]
    shuffle_total = [s["shuffle_total"] / scale for _, s in summaries]

    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(13, 5.5))

    ax1.plot(x_vals, total_wall, marker="o", linewidth=2, label="Total (wall-clock)")
    ax1.plot(x_vals, clean_wall, marker="s", linestyle="--", label="Cleaning (3 jobs)")
    ax1.plot(x_vals, graph_wall, marker="^", linestyle="--", label="Graph (max nodes/edges)")
    ax1.plot(x_vals, stats_wall, marker="d", linestyle="--", label="Stats (map-only)")
    ax1.set_xscale("log")
    ax1.set_xticks(x_vals)
    ax1.set_xticklabels(labels)
    ax1.set_ylim(bottom=0)
    ax1.set_xlabel("Taille du jeu de données (lignes brutes, échelle log)")
    ax1.set_ylabel("Durée d'exécution (s)")
    ax1.set_title("Temps d'exécution par phase")
    ax1.grid(True, linestyle=":", alpha=0.6)
    ax1.legend(loc="upper left", fontsize="small")

    ax2.plot(x_vals, hdfs_read, marker="o", linewidth=2, label="HDFS lu")
    ax2.plot(x_vals, hdfs_written, marker="s", linewidth=2, label="HDFS écrit")
    ax2.plot(x_vals, shuffle_total, marker="^", linewidth=2, label="Shuffle total")
    ax2.set_xscale("log")
    ax2.set_xticks(x_vals)
    ax2.set_xticklabels(labels)
    ax2.set_ylim(bottom=0)
    ax2.set_xlabel("Taille du jeu de données (lignes brutes, échelle log)")
    ax2.set_ylabel(f"Volume total ({unit})")
    ax2.set_title("Volumes d'E/S et Shuffle cumulés")
    ax2.grid(True, linestyle=":", alpha=0.6)
    ax2.legend(loc="upper left", fontsize="small")

    fig.suptitle("Benchmarks MapReduce — Pipeline PLE (k=1)", fontsize=13)
    fig.tight_layout()
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    fig.savefig(path, dpi=150)
    plt.close(fig)
    return True


def main():
    parser = argparse.ArgumentParser(description="Extrait les métriques de benchmark des logs Hadoop")
    parser.add_argument("logs", nargs="*", default=["logs_lsd"], help="Dossier(s) ou fichier(s) .log")
    parser.add_argument("--all", action="store_true", help="Conserver tous les logs complets en cas de doublon")
    parser.add_argument("--markdown", help="Écrit les tableaux Markdown dans ce fichier")
    parser.add_argument("--csv", help="Écrit les métriques brutes par job dans ce CSV")
    parser.add_argument("--plot", help="Génère le graphique Matplotlib PNG à ce chemin")
    args = parser.parse_args()

    paths = collect_logs(args.logs)
    if not paths:
        print("Aucun fichier .log trouvé.", file=sys.stderr)
        return 1

    parsed = []
    skipped = []
    for path in paths:
        result = parse_log(path)
        if result is None:
            skipped.append(os.path.basename(path))
            continue
        parsed.append(result)

    if skipped:
        print(f"Logs incomplets ignorés ({len(skipped)}) : {', '.join(skipped)}", file=sys.stderr)

    if not parsed:
        print("Aucun log complet (6 jobs terminés avec succès) trouvé.", file=sys.stderr)
        return 1

    if not args.all:
        latest = {}
        for run in parsed:
            key = (run["dataset"], run["sizes"])
            if key not in latest or run["run_ts"] >= latest[key]["run_ts"]:
                latest[key] = run
        runs = list(latest.values())
    else:
        runs = parsed

    runs.sort(key=dataset_sort_key)

    md = render_markdown(runs)
    print(md)

    if args.markdown:
        os.makedirs(os.path.dirname(args.markdown) or ".", exist_ok=True)
        with open(args.markdown, "w", encoding="utf-8") as handle:
            handle.write(md)
        print(f"Markdown écrit : {args.markdown}", file=sys.stderr)

    if args.csv:
        write_csv(runs, args.csv)
        print(f"CSV écrit : {args.csv}", file=sys.stderr)

    if args.plot:
        if write_plot(runs, args.plot):
            print(f"Graphique écrit : {args.plot}", file=sys.stderr)

    return 0


if __name__ == "__main__":
    sys.exit(main())
