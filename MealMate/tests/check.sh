#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
node ui/build.mjs
node tests/auto.cjs
node tests/search.cjs
node tests/flow.cjs
node logic/test.js
node mac/test.js
bash -n android-mac.sh
python3 tests/mock_install.py
javac -source 17 -target 17 -encoding UTF-8 -d "$work" \
  app/src/main/java/cn/fanbibi/local/{AutoRoute,DishCards,QuoteCheck,PriceSession,TextRows}.java native-tests/*.java
for suite in AutoRouteTest QuoteCheckTest PriceSessionTest TextRowsTest DishCardsTest DiscoveryTest SearchToQuoteTest; do
  java -cp "$work" "cn.fanbibi.local.$suite"
done
