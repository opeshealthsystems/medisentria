import { ReportExport } from './ReportExport';

/** The same governed export with the wording of the programme and logistics report pages. */
export function ExportCsv({ path, filename }: { path: string; filename: string }) { return <ReportExport path={path} filename={filename} label="exportCsv" />; }
