#!/bin/bash
# Builds Chunk-Vote.exe and the files for the in-app update (into release/). Notes: one per argument.
set -e
cd "$(dirname "$0")/.."; R=$PWD
V=$(node -p "require('./launcher/package.json').version"); ENGINE=$(node -p "require('./launcher/package.json').devDependencies.electron")
grep -q "version = \"$ENGINE\"" starter/main.go; [ -f "launcher/assets/mods/chunk-vote-$V.jar" ]
(cd launcher && rm -rf dist && npx electron-builder --win dir --publish never | grep -iE 'error|⨯' || true)
rm -f starter/payload.zip; (cd launcher/dist/win-unpacked/resources && zip -qr "$R/starter/payload.zip" app.asar app.asar.unpacked)
npx --prefix launcher asar list launcher/dist/win-unpacked/resources/app.asar | grep -q '^/node_modules/ws/package.json' || { echo "libraries are missing from the app"; exit 1; }
echo "$V" > starter/version.txt
cd starter
go run github.com/tc-hib/go-winres@latest make --arch amd64
CGO_ENABLED=0 GOOS=windows GOARCH=amd64 go build -ldflags '-s -w' -o "$R/Chunk-Vote.exe" .
cd ..; rm -rf release; mkdir release
cp starter/payload.zip "release/chunk-vote-$V.zip"; cp Chunk-Vote.exe release/
(cd release && zip -q Chunk-Vote.zip Chunk-Vote.exe)
node -e 'const fs=require("fs"),c=require("crypto"),[v,engine,...notes]=process.argv.slice(1),file=`chunk-vote-${v}.zip`,b=fs.readFileSync("release/"+file);
fs.writeFileSync("release/latest.json",JSON.stringify({version:v,engine,file,size:b.length,sha256:c.createHash("sha256").update(b).digest("hex"),notes},null,2)+"\n")' "$V" "$ENGINE" "$@"
ls -l release
