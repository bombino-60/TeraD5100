#!/usr/bin/env python3
"""Genera CommandCatalog.java dal catalogo JSON dei codici Tera D5100.

Uso: python tools/gen_catalog.py   (dalla cartella del progetto)
"""
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'commands', 'tera-d5100-commands.json')
DST = os.path.join(ROOT, 'android', 'src', 'it', 'terad5100', 'core', 'CommandCatalog.java')

ALLOWED_ACTIONS = {'set', 'all_sym', 'factory_default', 'firmware', 'pairing', 'query_records',
                   'query_battery', 'upload_all', 'clear_memory', 'prefix', 'suffix', 'hide_first', 'hide_last'}


def java_str(s):
    return '"' + s.replace('\\', '\\\\').replace('"', '\\"').replace('\n', '\\n').replace('\r', '\\r') + '"'


def main():
    data = json.load(open(SRC, encoding='utf-8'))
    cmds = data['commands']
    seen = {}
    for i, c in enumerate(cmds):
        key = c['code'].strip().upper()
        if key in seen:
            print('ERRORE: codice duplicato %s (%s / %s)' % (c['code'], seen[key], c['label']), file=sys.stderr)
            sys.exit(1)
        seen[key] = c['label']
        if c['action'] not in ALLOWED_ACTIONS:
            print('ERRORE: azione sconosciuta %s per %s' % (c['action'], c['code']), file=sys.stderr)
            sys.exit(1)
        if c['action'] == 'set' and (not c.get('field') or c.get('value') is None):
            print('ERRORE: set senza field/value per %s' % c['code'], file=sys.stderr)
            sys.exit(1)

    lines = []
    lines.append('package it.terad5100.core;')
    lines.append('')
    lines.append('import java.util.HashMap;')
    lines.append('import java.util.Locale;')
    lines.append('import java.util.Map;')
    lines.append('')
    lines.append('/**')
    lines.append(' * Catalogo dei codici di configurazione Tera D5100 (manuale %s).' % data['meta']['manual'])
    lines.append(' * FILE GENERATO da tools/gen_catalog.py a partire da commands/tera-d5100-commands.json: non modificare a mano.')
    lines.append(' */')
    lines.append('public final class CommandCatalog {')
    lines.append('    public static final class Entry {')
    lines.append('        public final String code;')
    lines.append('        public final String group;')
    lines.append('        public final String label;')
    lines.append('        public final String action;')
    lines.append('        public final String field;')
    lines.append('        public final String value;')
    lines.append('        public final boolean isDefault;')
    lines.append('')
    lines.append('        Entry(String code, String group, String label, String action, String field, String value, boolean isDefault) {')
    lines.append('            this.code = code;')
    lines.append('            this.group = group;')
    lines.append('            this.label = label;')
    lines.append('            this.action = action;')
    lines.append('            this.field = field == null ? "" : field;')
    lines.append('            this.value = value == null ? "" : value;')
    lines.append('            this.isDefault = isDefault;')
    lines.append('        }')
    lines.append('    }')
    lines.append('')
    lines.append('    private static final Entry[] ALL = {')
    for c in cmds:
        lines.append('        new Entry(%s, %s, %s, %s, %s, %s, %s),' % (
            java_str(c['code']), java_str(c['group']), java_str(c['label']), java_str(c['action']),
            java_str(c.get('field', '')), java_str(c.get('value', '')), 'true' if c.get('default') else 'false'))
    lines.append('    };')
    lines.append('')
    lines.append('    private static final Map<String, Entry> BY_CODE = new HashMap<String, Entry>();')
    lines.append('')
    lines.append('    static {')
    lines.append('        for (Entry e : ALL) {')
    lines.append('            String key = e.code.trim().toUpperCase(Locale.ROOT);')
    lines.append('            if (BY_CODE.put(key, e) != null) throw new IllegalStateException("Codice duplicato nel catalogo: " + key);')
    lines.append('        }')
    lines.append('    }')
    lines.append('')
    lines.append('    private CommandCatalog() {}')
    lines.append('')
    lines.append('    public static Entry find(String code) {')
    lines.append('        if (code == null) return null;')
    lines.append('        return BY_CODE.get(code.trim().toUpperCase(Locale.ROOT));')
    lines.append('    }')
    lines.append('')
    lines.append('    public static Entry[] all() {')
    lines.append('        return ALL.clone();')
    lines.append('    }')
    lines.append('}')
    lines.append('')

    os.makedirs(os.path.dirname(DST), exist_ok=True)
    with open(DST, 'w', encoding='utf-8', newline='\n') as f:
        f.write('\n'.join(lines))
    print('Generato %s con %d comandi.' % (DST, len(cmds)))


if __name__ == '__main__':
    main()
