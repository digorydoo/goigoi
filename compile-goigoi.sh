#!/bin/bash

set -e
set -o pipefail

GOIGOIDIR="$HOME/Develop/goigoi-app"
COMPILER="$GOIGOIDIR/goigoi-compiler/build/libs/goigoi-compiler.jar"
JSON_INDEX_DIR="$HOME/Develop/japanese-db/derived/goigoi"

# @param $1 STUDY_LANG
function cleanCompileWithDefaultArgs {
   STUDY_LANG="$1"
   SRCDIR="$GOIGOIDIR/goigoi-xml/voc_$STUDY_LANG"

   if [[ ! -d "$SRCDIR" ]]; then
      2>&1 echo "Directory not accessible: $SRCDIR"
      exit 1
   fi

   DSTDIR="$GOIGOIDIR/app/src/main/assets/voc_${STUDY_LANG}"

   if [[ -d "$DSTDIR" ]]; then
      rm -rf "$DSTDIR"
   fi

   mkdir "$DSTDIR"

   OUTFILE="$GOIGOIDIR/out_${STUDY_LANG}.txt"

   if [[ -f "$OUTFILE" ]]; then
      rm "$OUTFILE"
   fi

   echo "THIS FILE WAS AUTOMATICALLY GENERATED, DO NOT EDIT!" > "$OUTFILE"

   ARGS=()
   ARGS+=(--input-dir="$SRCDIR")
   ARGS+=(--output-dir="$DSTDIR")

   if [[ -d "$JSON_INDEX_DIR" ]]; then
      ARGS+=(--word-index="$JSON_INDEX_DIR/words.json")
      ARGS+=(--phrase-index="$JSON_INDEX_DIR/phrases.json")
      ARGS+=(--sentence-index="$JSON_INDEX_DIR/sentences.json")
   else
      echo "Warning: Path does not exist: $JSON_INDEX_DIR" | tee -a "$OUTFILE"
      echo "JSON indices will not get written" | tee -a "$OUTFILE"
   fi

   cd "$GOIGOIDIR"
   java -jar "$COMPILER" "${ARGS[@]}" | tee -a "$OUTFILE"
   echo | tee -a "$OUTFILE"

   cd "$DSTDIR"/..
   du -shA "voc_$STUDY_LANG/" | tee -a "$OUTFILE"
}

if [[ "$#" == 0 ]]; then
   # When no argument is given, call the compiler with default arguments, and write the OUTFILE.
   cleanCompileWithDefaultArgs ja
else
   # When an argument is given, just call the compiler with those arguments, and no side-effects.
   java -jar "$COMPILER" "$@"
fi
