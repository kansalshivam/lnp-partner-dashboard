import file from "../../sample/sample.json?raw";
import type { Me, Settings, Table } from "./client";

/** Made-up answers for preview.html (npm run build:preview). Never part of the normal build. */
interface Sample {
  readAt: string;
  me: Me;
  settings: Settings;
  figures: Record<string, Table>;
  lists: Record<string, Table>;
}

const DAY = 86_400_000;

/** The sample with every date moved forward by whole days, so it always looks as if it was read today. */
function load(): Sample {
  const { readAt } = JSON.parse(file) as Sample;
  const move = Math.floor((Date.now() - Date.parse(readAt)) / DAY) * DAY;
  const moved = file.replace(/"(\d{4}-\d{2}-\d{2})(T[\d:.]+Z)?"/g, (_, day: string, time?: string) =>
    `"${new Date(Date.parse(day) + move).toISOString().slice(0, 10)}${time ?? ""}"`);
  return JSON.parse(moved) as Sample;
}

export const sample = load();
