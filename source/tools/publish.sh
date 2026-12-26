#!/bin/bash
# Puts release/ and the source code into the checkout of the GitHub repository. Usage: tools/publish.sh /path/to/chunk-vote
set -e
cd "$(dirname "$0")/.."; REPO=$1; Z=$PWD/Chunk-Vote-source.zip; [ -f "$REPO/latest.json" ]
cp release/Chunk-Vote.zip .; rm -f "$Z"
zip -qr "$Z" README.md LICENSE THIRD-PARTY.md .gitignore mod launcher starter tools -x '*/node_modules/*' '*/dist/*' '*/build/*' '*/.gradle/*' '*/run/*' 'starter/payload.zip' '*__pycache__*'
cp release/* LICENSE THIRD-PARTY.md "$REPO/"; cd "$REPO"; rm -rf source; unzip -qo "$Z" -d source
ls -t chunk-vote-*.zip | tail -n +3 | xargs -r rm -- # keep the one before, for apps that still see the old list
