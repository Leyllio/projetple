#!/usr/bin/env bash
set -euo pipefail

# Déploiement générique du projet PLE sur LSD (sans login codé en dur)

usage() {
  cat <<'EOF'
Usage: ./my_deploy_lsd.sh [--build] <user@lsd|alias_ssh> [repertoire_distant]

Options:
  --build              Lance `mvn test package` avant le transfert
                       (effectué automatiquement si target/ple-projet.jar est absent)
  -h, --help           Affiche cette aide

Arguments:
  <user@lsd|alias_ssh> Cible SSH (peut aussi être définie via LSD_HOST)
  [repertoire_distant] Dossier relatif au $HOME distant (défaut: projetPLE)

Exemples:
  ./my_deploy_lsd.sh monlogin@lsd
  ./my_deploy_lsd.sh --build monlogin@lsd projetPLE
  LSD_HOST=lsd ./my_deploy_lsd.sh
EOF
}

BUILD=false
POSITIONAL=()
for arg in "$@"; do
  case "$arg" in
    --build)
      BUILD=true
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    -*)
      echo "ERREUR: option inconnue: $arg" >&2
      usage >&2
      exit 2
      ;;
    *)
      POSITIONAL+=("$arg")
      ;;
  esac
done

LSD_TARGET="${POSITIONAL[0]:-${LSD_HOST:-}}"
REMOTE_DIR="${POSITIONAL[1]:-projetPLE}"
JAR_FILE="target/ple-projet.jar"

if [[ -z "$LSD_TARGET" ]]; then
  echo "ERREUR: cible SSH manquante (fournir <user@lsd> ou définir LSD_HOST)." >&2
  usage >&2
  exit 2
fi

if [[ "$BUILD" == "true" || ! -f "$JAR_FILE" ]]; then
  echo "[1/4] Construction du jar (mvn test package)..."
  mvn test package
else
  echo "[1/4] Utilisation du jar existant: $JAR_FILE (utilisez --build pour recompiler)"
fi

if [[ ! -f "$JAR_FILE" ]]; then
  echo "ERREUR: jar introuvable après build: $JAR_FILE" >&2
  exit 1
fi

echo "[2/4] Préparation du répertoire distant ($LSD_TARGET:~/$REMOTE_DIR)..."
ssh -o ForwardX11=no "$LSD_TARGET" "mkdir -p \"$REMOTE_DIR\" \"$REMOTE_DIR/logs\""

echo "[3/4] Transfert du jar, de my_run_pipeline.sh et de sample_raw.jsonl..."
scp "$JAR_FILE" my_run_pipeline.sh data/sample_raw.jsonl "${LSD_TARGET}:${REMOTE_DIR}/"

echo "[4/4] Activation des droits d'exécution sur my_run_pipeline.sh..."
ssh -o ForwardX11=no "$LSD_TARGET" "chmod +x \"$REMOTE_DIR/my_run_pipeline.sh\""

cat <<EOF

=== Déploiement terminé ===

Prochaines étapes sur LSD :
  ssh -o ForwardX11=no $LSD_TARGET
  kinit
  cd ~/$REMOTE_DIR

  # Test rapide (100K)
  ./my_run_pipeline.sh 100K

  # Échantillon 1M (recommandé pour valider la normalisation corrigée)
  ./my_run_pipeline.sh 1M

  # Dataset complet (21,5 Go, ~35M parties, compression intermédiaire auto)
  ./my_run_pipeline.sh full

  # Variante : autre taille d'archétype (ex. decks complets k=8)
  ./my_run_pipeline.sh 1M 8
EOF
