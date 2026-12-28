"""Assembla l'APK non allineato: base.apk + classes.dex (ZIP_STORED) e resources.arsc non compresso."""
import sys
import zipfile

base_apk, dex_path, out_apk = sys.argv[1], sys.argv[2], sys.argv[3]
with zipfile.ZipFile(base_apk, "r") as zin, zipfile.ZipFile(out_apk, "w") as zout:
    names = set()
    for item in zin.infolist():
        names.add(item.filename)
        data = zin.read(item.filename)
        if item.filename == "resources.arsc":
            zi = zipfile.ZipInfo(item.filename)
            zi.compress_type = zipfile.ZIP_STORED
            zi.external_attr = item.external_attr
            zout.writestr(zi, data)
        else:
            zi = zipfile.ZipInfo(item.filename, date_time=item.date_time)
            zi.compress_type = item.compress_type
            zi.external_attr = item.external_attr
            zout.writestr(zi, data)
    if "classes.dex" not in names:
        zi = zipfile.ZipInfo("classes.dex")
        zi.compress_type = zipfile.ZIP_STORED
        with open(dex_path, "rb") as f:
            zout.writestr(zi, f.read())
print("APK non allineato creato:", out_apk)
