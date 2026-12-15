/** How much document data the AI gets on this instance. Set in the settings, named wherever it shows. */
export const DATA_MODES = [
  { id: 'FULL', label: 'Values', hint: 'Cell values, a step at a time' },
  { id: 'TOTALS', label: 'Totals', hint: 'Sums and counts over 5+ values, never a single cell' },
  { id: 'STRUCTURE', label: 'Structure', hint: 'Column names, types and formulas, no values' },
];
