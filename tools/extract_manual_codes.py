#!/usr/bin/env python3
"""Estrae i codici a barre dal PDF del manuale Tera D5100 (TR-UM017-IT-ZQ Ver.02.1.04).

Uso:
    python tools/extract_manual_codes.py "E:\\OneDrive\\download\\D1eQw-k4u2L.pdf"
    python tools/extract_manual_codes.py manuale.pdf --dpi 450 --pages 44-62

Richiede: pymupdf, pillow, zxing-cpp, numpy, opencv-python (solo per la modalita' ad alta risoluzione).
Le pagine stampate 01..66 corrispondono alle pagine PDF 05..70 (le prime 4 sono copertina/indice).
I codici di configurazione del manuale sono Code 128 (es. %%SpecCode10, 66C781, 6DB7A1, ...);
i caratteri dell'Appendice 1 sono "%%" + esadecimale del codice ASCII (%%20..%%7F), quelli di
controllo %%01..%%1F. Le pagine 35-36 sono tabelle senza barcode; le pagine 38-43 sono immagini
a bassa risoluzione (alcuni barcode non sono decodificabili: vedi README, sezione 8).
"""
import argparse
import json
import os

import pymupdf
import zxingcpp
from PIL import Image


def decode_page(page, dpi):
    pix = page.get_pixmap(dpi=dpi)
    img = Image.frombytes("RGB", (pix.width, pix.height), pix.samples)
    res = zxingcpp.read_barcodes(img, formats=[zxingcpp.BarcodeFormat.Code128, zxingcpp.BarcodeFormat.QRCode])
    items = []
    for r in res:
        pos = r.position
        items.append({
            "text": r.text,
            "format": str(r.format),
            "x": int((pos.top_left.x + pos.bottom_right.x) / 2),
            "y": int((pos.top_left.y + pos.bottom_right.y) / 2),
        })
    items.sort(key=lambda t: (t["y"] // 60, t["x"]))
    return items


def main():
    ap = argparse.ArgumentParser(description="Decodifica i barcode del manuale Tera D5100")
    ap.add_argument("pdf", help="PDF del manuale utente Tera D5100")
    ap.add_argument("--dpi", type=int, default=220, help="risoluzione di rendering (default 220)")
    ap.add_argument("--pages", default="", help="intervallo di pagine PDF, es. 5-47 oppure 5,8,12 (default: tutte)")
    ap.add_argument("--json", default="", help="salva il risultato in un file JSON")
    args = ap.parse_args()

    doc = pymupdf.open(args.pdf)
    pages = list(range(1, doc.page_count + 1))
    if args.pages:
        pages = []
        for part in args.pages.split(","):
            if "-" in part:
                a, b = part.split("-")
                pages.extend(range(int(a), int(b) + 1))
            else:
                pages.append(int(part))

    all_items = []
    for n in pages:
        items = decode_page(doc[n - 1], args.dpi)
        all_items.append({"pdf_page": n, "printed_page": n - 4, "items": items})
        print(f"PDF {n:02d} (stampa {n - 4:02d}): {len(items)} codici")
        for it in items:
            print(f"    x={it['x']:4d} y={it['y']:4d}  {it['text']!r}")
    if args.json:
        with open(args.json, "w", encoding="utf-8") as f:
            json.dump(all_items, f, ensure_ascii=False, indent=1)
        print("Salvato:", os.path.abspath(args.json))


if __name__ == "__main__":
    main()
