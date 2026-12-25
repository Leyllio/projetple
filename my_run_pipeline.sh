#!/usr/bin/env bash
set -euo pipefail

# Exécution du pipeline PLE sur LSD (YARN + HDFS, sans login codé en dur)

usage() {
  cat <<'EOF'
Usage: ./my_run_pipeline.sh [taille] [archetype_sizes]

Arguments:
  taille           100K | 200K | 500K | 1M | 10M | full (défaut: 1M)
  archetype_sizes  Paramètre ple.archetype.sizes (défaut: 1)

Variables d'environnement optionnelles:
  HDFS_USER              Utilisateur HDFS (défaut: $USER)
  WORK_DIR               Dossier local de travail (défaut: $HOME/projetPLE)
  JAR_PATH               Chemin du jar local (défaut: $WORK_DIR/ple-projet.jar)
  COMPRESS_INTERMEDIATE  true|false (défaut: true pour 10M et full, false sinon)
  CLEAN_OUTPUT           true|false pour supprimer le dossier de sortie HDFS existant (défaut: false)

Exemples:
  ./my_run_pipeline.sh 100K
  ./my_run_pipeline.sh 1M 1
  ./my_run_pipeline.sh 1M 8
  ./my_run_pipeline.sh full
  CLEAN_OUTPUT=true ./my_run_pipeline.sh 1M
EOF
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

RAW_SIZE="${1-1M}"
ARCHETYPE_SIZES="${2:-1}"

case "$RAW_SIZE" in
  100K|200K|500K|1M|10M)
    LABEL="$RAW_SIZE"
    INPUT_FILE="/user/auber/data_ple/clash_royale/raw_data_${RAW_SIZE}.json"
    DEFAULT_COMPRESS="false"
    if [[ "$RAW_SIZE" == "10M" ]]; then
      DEFAULT_COMPRESS="true"
    fi
    ;;
  full|"")
    LABEL="full"
    INPUT_FILE="/user/auber/data_ple/clash_royale/raw_data.json"
    DEFAULT_COMPRESS="true"
    ;;
  *)
    echo "ERREUR: taille invalide: '$RAW_SIZE'" >&2
    usage >&2
    exit 2
    ;;
esac

HDFS_USER="${HDFS_USER:-$USER}"
WORK_DIR="${WORK_DIR:-${HOME%/}/projetPLE}"
JAR_PATH="${JAR_PATH:-$WORK_DIR/ple-projet.jar}"
COMPRESS_INTERMEDIATE="${COMPRESS_INTERMEDIATE:-$DEFAULT_COMPRESS}"
CLEAN_OUTPUT="${CLEAN_OUTPUT:-false}"

SIZE_SLUG="${ARCHETYPE_SIZES//,/_}"
OUTPUT_DIR="/user/${HDFS_USER}/projetPLE/out_${LABEL}_k${SIZE_SLUG}"
LOG_DIR="$WORK_DIR/logs"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
LOG_FILE="$LOG_DIR/run_${LABEL}_k${SIZE_SLUG}_${TIMESTAMP}.log"
STATS_LOCAL="$WORK_DIR/stats_${LABEL}_k${SIZE_SLUG}.csv"

echo "==================================================="
echo "  EXÉCUTION DU PIPELINE PLE SUR LSD (YARN + HDFS)"
echo "==================================================="
echo "Dataset              : $LABEL"
echo "Entrée HDFS          : hdfs://$INPUT_FILE"
echo "Sortie HDFS          : hdfs://$OUTPUT_DIR"
echo "Archétypes (sizes)   : $ARCHETYPE_SIZES"
echo "Compression interm.  : $COMPRESS_INTERMEDIATE"
echo "Jar local            : $JAR_PATH"
echo "Journal local        : $LOG_FILE"
echo "==================================================="
echo ""

if [[ "$LABEL" == "full" ]]; then
  echo "ATTENTION : dataset complet (21,5 Go, ~35M parties)."
  echo ""
fi

echo "[1/5] Vérification du jar et des données HDFS..."
if [[ ! -f "$JAR_PATH" ]]; then
  echo "ERREUR: jar introuvable: $JAR_PATH" >&2
  exit 1
fi

if ! hdfs dfs -test -f "$INPUT_FILE"; then
  echo "ERREUR: fichier d'entrée HDFS introuvable: $INPUT_FILE" >&2
  echo "Vérifiez votre ticket Kerberos (kinit) et le chemin HDFS." >&2
  exit 1
fi

SIZE_DISPLAY="$(hdfs dfs -du -h "$INPUT_FILE" | awk '{print $1 " " $2}')"
echo "  OK — entrée trouvée ($SIZE_DISPLAY)"

echo "[2/5] Préparation des répertoires..."
mkdir -p "$LOG_DIR"
hdfs dfs -mkdir -p "/user/${HDFS_USER}/projetPLE"

if hdfs dfs -test -e "$OUTPUT_DIR"; then
  if [[ "$CLEAN_OUTPUT" == "true" ]]; then
    echo "  Suppression de la sortie existante: $OUTPUT_DIR"
    hdfs dfs -rm -r -f "$OUTPUT_DIR"
  else
    echo "ERREUR: le dossier de sortie HDFS existe déjà: $OUTPUT_DIR" >&2
    echo "Supprimez-le avec :" >&2
    echo "  hdfs dfs -rm -r \"$OUTPUT_DIR\"" >&2
    echo "Ou relancez avec :" >&2
    echo "  CLEAN_OUTPUT=true $0 \"$LABEL\" \"$ARCHETYPE_SIZES\"" >&2
    exit 1
  fi
fi

echo "[3/5] Lancement du pipeline MapReduce via yarn jar..."
START_TS="$(date +%s)"
yarn jar "$JAR_PATH" \
  -Dple.archetype.sizes="$ARCHETYPE_SIZES" \
  -Dple.compress.intermediate="$COMPRESS_INTERMEDIATE" \
  all "hdfs://$INPUT_FILE" "hdfs://$OUTPUT_DIR" 2>&1 | tee "$LOG_FILE"
END_TS="$(date +%s)"
ELAPSED=$((END_TS - START_TS))

echo ""
echo "[4/5] Vérification des sorties HDFS (durée totale : ${ELAPSED}s)..."
hdfs dfs -du -h "$OUTPUT_DIR"

echo ""
echo "[5/5] Fusion locale des statistiques dans $STATS_LOCAL..."
rm -f "$STATS_LOCAL"
hdfs dfs -getmerge "$OUTPUT_DIR/stats" "$STATS_LOCAL"

cat <<EOF

===================================================
  PIPELINE TERMINÉ EN ${ELAPSED}s
===================================================
Fichier stats local : $STATS_LOCAL
Journal / compteurs : $LOG_FILE

Commandes sur votre machine locale :
  scp ${HDFS_USER}@lsd:$STATS_LOCAL data/generated/
  python3 python/analyse.py --chi2 --details data/generated/$(basename "$STATS_LOCAL") data/generated/resultat_${LABEL}_k${SIZE_SLUG}.png
===================================================
EOF
