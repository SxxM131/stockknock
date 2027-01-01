const formatter = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul', year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
});

export function formatLastUpdated(value?: string) {
  if (!value) return '시각 미제공';
  // Previous Render builds sent UTC timestamps without an offset.
  const date = new Date(/(?:Z|[+-]\d\d:\d\d)$/.test(value) ? value : value + 'Z');
  return Number.isNaN(date.getTime()) ? '시각 미제공' : formatter.format(date) + ' KST';
}
