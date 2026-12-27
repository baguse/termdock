#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
GRADLE_FILE="$ROOT_DIR/app/build.gradle.kts"

usage() {
  cat <<EOF
Usage: $(basename "$0") [patch|minor|major|X.Y.Z] [--no-tag] [--push]

Bumps versionName and increments versionCode in app/build.gradle.kts,
creates a commit, and creates git tag v<versionName> (unless --no-tag is passed).

Examples:
  $(basename "$0") patch          # 0.1.0 -> 0.1.1, creates tag v0.1.1
  $(basename "$0") minor --push   # 0.1.0 -> 0.2.0, tags & pushes to origin
  $(basename "$0") 1.0.0          # sets 1.0.0, creates tag v1.0.0
EOF
}

BUMP_TYPE="patch"
CREATE_TAG=true
PUSH_CHANGES=false

for arg in "$@"; do
  case "$arg" in
    -h|--help)
      usage
      exit 0
      ;;
    --no-tag)
      CREATE_TAG=false
      ;;
    --push)
      PUSH_CHANGES=true
      ;;
    patch|minor|major)
      BUMP_TYPE="$arg"
      ;;
    *)
      if [[ "$arg" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
        BUMP_TYPE="$arg"
      else
        echo "Error: invalid argument '$arg'" >&2
        usage >&2
        exit 1
      fi
      ;;
  esac
done

if ! git -C "$ROOT_DIR" diff --quiet || ! git -C "$ROOT_DIR" diff --cached --quiet; then
  echo "Error: working tree has uncommitted changes. Commit or stash them first." >&2
  exit 1
fi

CURRENT_CODE=$(grep -E 'versionCode\s*=.*\?: [0-9]+' "$GRADLE_FILE" | sed -E 's/.*\?: ([0-9]+).*/\1/')
CURRENT_NAME=$(grep -E 'versionName\s*=.*\?: "[0-9]+\.[0-9]+\.[0-9]+"' "$GRADLE_FILE" | sed -E 's/.*\?: "([^"]+)".*/\1/')

if [[ -z "$CURRENT_CODE" || -z "$CURRENT_NAME" ]]; then
  echo "Error: could not parse versionCode/versionName from $GRADLE_FILE" >&2
  exit 1
fi

IFS='.' read -r MAJOR MINOR PATCH <<< "$CURRENT_NAME"

case "$BUMP_TYPE" in
  major)
    NEW_NAME="$((MAJOR + 1)).0.0"
    ;;
  minor)
    NEW_NAME="${MAJOR}.$((MINOR + 1)).0"
    ;;
  patch)
    NEW_NAME="${MAJOR}.${MINOR}.$((PATCH + 1))"
    ;;
  *)
    NEW_NAME="$BUMP_TYPE"
    ;;
esac

NEW_CODE=$((CURRENT_CODE + 1))

python3 - "$GRADLE_FILE" "$CURRENT_CODE" "$NEW_CODE" "$CURRENT_NAME" "$NEW_NAME" <<'PY'
import pathlib, sys
path, old_code, new_code, old_name, new_name = sys.argv[1:]
text = pathlib.Path(path).read_text()
text = text.replace(f'?: {old_code}', f'?: {new_code}', 1)
text = text.replace(f'?: "{old_name}"', f'?: "{new_name}"', 1)
pathlib.Path(path).write_text(text)
PY

echo "Bumped version: $CURRENT_NAME ($CURRENT_CODE) -> $NEW_NAME ($NEW_CODE)"

git -C "$ROOT_DIR" add app/build.gradle.kts
git -C "$ROOT_DIR" commit -m "chore: bump version to v${NEW_NAME}"

if [[ "$CREATE_TAG" == "true" ]]; then
  git -C "$ROOT_DIR" tag -a "v${NEW_NAME}" -m "Release v${NEW_NAME}"
  echo "Created tag v${NEW_NAME}"
fi

if [[ "$PUSH_CHANGES" == "true" ]]; then
  git -C "$ROOT_DIR" push origin HEAD
  if [[ "$CREATE_TAG" == "true" ]]; then
    git -C "$ROOT_DIR" push origin "v${NEW_NAME}"
  fi
  echo "Pushed commit and tag to origin."
else
  echo "Next: git push origin HEAD && git push origin v${NEW_NAME}"
fi
