import React from 'react';
import { FontAwesomeIcon } from '@fortawesome/react-fontawesome';
import { faCalendarDays } from '@fortawesome/free-solid-svg-icons';

import { DATE_RANGE_PRESETS, resolvePresetRange, type DateRangePreset, type DateRangeValue } from "../../../utils/dateRanges";

interface DateRangeFilterProps {
    idPrefix: string;
    value: DateRangeValue;
    onChange: (next: DateRangeValue) => void;
    tone?: 'primary' | 'success';
    isLoading?: boolean;
}

export const DateRangeFilter: React.FC<DateRangeFilterProps> = ({
    idPrefix,
    value,
    onChange,
    tone = 'primary',
    isLoading = false,
}) => {
    const activeClass = tone === 'success' ? 'btn-success fw-semibold' : 'btn-primary fw-semibold';

    const handleSelectPreset = (preset: Exclude<DateRangePreset, 'custom'>) => {
        onChange(resolvePresetRange(preset));
    };

    const handleEnableCustom = () => {
        if (value.preset === 'custom') return;
        const fallback = resolvePresetRange('30days');
        onChange({
            preset: 'custom',
            fromDate: value.fromDate || fallback.fromDate,
            toDate: value.toDate || fallback.toDate,
        });
    };

    return (
        <div className="d-flex flex-column gap-2 mb-3">
            <div className="d-flex align-items-center flex-wrap gap-1">
                {DATE_RANGE_PRESETS.map((item) => (
                    <button
                        key={item.key}
                        type="button"
                        className={`btn btn-sm px-2 py-1 ${value.preset === item.key ? activeClass : 'btn-outline-secondary'}`}
                        style={{ fontSize: '0.78rem' }}
                        aria-pressed={value.preset === item.key}
                        onClick={() => handleSelectPreset(item.key)}
                    >
                        {item.label}
                    </button>
                ))}
                <button
                    type="button"
                    className={`btn btn-sm px-2 py-1 ${value.preset === 'custom' ? activeClass : 'btn-outline-secondary'}`}
                    style={{ fontSize: '0.78rem' }}
                    aria-pressed={value.preset === 'custom'}
                    onClick={handleEnableCustom}
                >
                    <FontAwesomeIcon icon={faCalendarDays} className="me-1" />
                    Tùy chọn
                </button>
                {isLoading && (
                    <div
                        className={`spinner-border spinner-border-sm ms-1 ${tone === 'success' ? 'text-success' : 'text-primary'}`}
                        role="status"
                    >
                        <span className="visually-hidden">Đang tải...</span>
                    </div>
                )}
            </div>

            {value.preset === 'custom' && (
                <div className="d-flex align-items-center flex-wrap gap-2 p-2 bg-light rounded-3 border border-light-subtle">
                    <div className="d-flex align-items-center gap-1">
                        <label htmlFor={`${idPrefix}-from-date`} className="text-muted small mb-0 text-nowrap">
                            Từ:
                        </label>
                        <input
                            id={`${idPrefix}-from-date`}
                            type="date"
                            className="form-control form-control-sm bg-white border-secondary-subtle"
                            style={{ width: 'auto', fontSize: '0.82rem' }}
                            value={value.fromDate}
                            max={value.toDate || undefined}
                            onChange={(e) => onChange({ ...value, preset: 'custom', fromDate: e.target.value })}
                        />
                    </div>
                    <div className="d-flex align-items-center gap-1">
                        <label htmlFor={`${idPrefix}-to-date`} className="text-muted small mb-0 text-nowrap">
                            Đến:
                        </label>
                        <input
                            id={`${idPrefix}-to-date`}
                            type="date"
                            className="form-control form-control-sm bg-white border-secondary-subtle"
                            style={{ width: 'auto', fontSize: '0.82rem' }}
                            value={value.toDate}
                            min={value.fromDate || undefined}
                            onChange={(e) => onChange({ ...value, preset: 'custom', toDate: e.target.value })}
                        />
                    </div>
                </div>
            )}
        </div>
    );
};

