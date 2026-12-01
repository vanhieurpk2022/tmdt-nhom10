export type DateRangePreset = 'today' | '7days' | '30days' | 'thismonth' | 'lastmonth' | 'thisyear' | '6months' | '1year' | 'all' | 'custom';

export interface DateRangeValue {
    preset: DateRangePreset;
    fromDate: string;
    toDate: string;
}

export const DATE_RANGE_PRESETS: Array<{ key: Exclude<DateRangePreset, 'custom'>; label: string }> = [
    { key: 'today', label: 'Hôm nay' },
    { key: '7days', label: '7 ngày' },
    { key: '30days', label: '30 ngày' },
    { key: 'thismonth', label: 'Tháng này' },
    { key: 'lastmonth', label: 'Tháng trước' },
    { key: 'thisyear', label: 'Năm nay' },
    { key: '6months', label: '6 tháng' },
    { key: '1year', label: '1 năm' },
    { key: 'all', label: 'Tất cả' },
];

/** Format Date → YYYY-MM-DD theo giờ local cho input[type=date] */
export function toInputDate(d: Date): string {
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
}

/** Parse chuỗi YYYY-MM-DD theo giờ local (tránh lệch múi giờ UTC của new Date("YYYY-MM-DD")) */
export function parseLocalDate(value: string): Date | null {
    const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value.trim());
    if (!match) return null;
    const year = Number(match[1]);
    const month = Number(match[2]) - 1;
    const day = Number(match[3]);
    const parsed = new Date(year, month, day);
    if (
        parsed.getFullYear() !== year ||
        parsed.getMonth() !== month ||
        parsed.getDate() !== day
    ) {
        return null;
    }
    return parsed;
}

/** Tạo khoảng [fromDate, toDate] theo preset tính đến hôm nay */
export function resolvePresetRange(preset: Exclude<DateRangePreset, 'custom'>, now = new Date()): DateRangeValue {
    const end = new Date(now.getFullYear(), now.getMonth(), now.getDate());
    const start = new Date(end);

    switch (preset) {
        case 'today':
            return { preset, fromDate: toInputDate(end), toDate: toInputDate(end) };
        case '7days':
            start.setDate(end.getDate() - 6);
            return { preset, fromDate: toInputDate(start), toDate: toInputDate(end) };
        case '30days':
            start.setDate(end.getDate() - 29);
            return { preset, fromDate: toInputDate(start), toDate: toInputDate(end) };
        case '6months':
            start.setDate(1);
            start.setMonth(end.getMonth() - 6);
            start.setDate(Math.min(end.getDate(), new Date(start.getFullYear(), start.getMonth() + 1, 0).getDate()) + 1);
            return { preset, fromDate: toInputDate(start), toDate: toInputDate(end) };
        case '1year':
            start.setDate(1);
            start.setFullYear(end.getFullYear() - 1);
            start.setDate(Math.min(end.getDate(), new Date(start.getFullYear(), start.getMonth() + 1, 0).getDate()) + 1);
            return { preset, fromDate: toInputDate(start), toDate: toInputDate(end) };
        case 'thismonth':
            start.setDate(1);
            return { preset, fromDate: toInputDate(start), toDate: toInputDate(end) };
        case 'lastmonth': {
            const previousEnd = new Date(end.getFullYear(), end.getMonth(), 0);
            const previousStart = new Date(previousEnd.getFullYear(), previousEnd.getMonth(), 1);
            return { preset, fromDate: toInputDate(previousStart), toDate: toInputDate(previousEnd) };
        }
        case 'thisyear':
            start.setMonth(0, 1);
            return { preset, fromDate: toInputDate(start), toDate: toInputDate(end) };
        case 'all':
        default:
            return { preset: 'all', fromDate: '', toDate: '' };
    }
}

export function formatDisplayDate(value: string): string {
    const parsed = parseLocalDate(value);
    if (!parsed) return value;
    const d = String(parsed.getDate()).padStart(2, '0');
    const m = String(parsed.getMonth() + 1).padStart(2, '0');
    return `${d}/${m}/${parsed.getFullYear()}`;
}
