export function downloadReportCsv(name: string, rows: (string | number)[][]) {
    const escape = (value: string | number) => {
        let text = String(value);
        if (typeof value === 'string' && /^[=+\-@\t\r\n]/.test(text)) text = "'" + text;
        return '"' + text.replaceAll('"', '""') + '"';
    };
    const blob = new Blob(['\uFEFF' + rows.map(row => row.map(escape).join(',')).join('\r\n')], { type: 'text/csv;charset=utf-8' });
    downloadReportBlob(name, blob);
}

export function downloadReportBlob(name: string, blob: Blob) {
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a'); link.href = url; link.download = name;
    link.click(); setTimeout(() => URL.revokeObjectURL(url), 1000);
}
