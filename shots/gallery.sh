#!/bin/sh
# Regenera shots/index.html con todas las capturas, la más nueva primero.
cd "$(dirname "$0")"
{
  echo '<!doctype html><meta charset="utf-8"><meta http-equiv="refresh" content="3"><title>FreeLumenOS · capturas</title>'
  echo '<style>body{background:#111;color:#ddd;font:14px system-ui;margin:16px}figure{margin:0 0 24px}img{width:100%;max-width:1280px;border:1px solid #333;border-radius:8px}figcaption{margin:6px 0;color:#9cf;font-size:16px}</style>'
  for f in $(ls -t *.png 2>/dev/null); do echo "<figure><figcaption>$f</figcaption><img src=\"$f?$(date +%s)\"></figure>"; done
} > index.html
