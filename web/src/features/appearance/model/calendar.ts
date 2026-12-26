import type { SceneId, SeasonId } from "../../../shared/themes.ts";

/** Of the northern hemisphere. The app does the same in `Calendar.kt`: both are checked against `themes/calendar.json`. */
const SEASON_OF_MONTH: SeasonId[] = ["winter", "winter", "spring", "spring", "spring", "summer", "summer", "summer", "autumn", "autumn", "autumn", "winter"];

/** The season of a day, and what there is to see: the season itself or, over it, a special date. */
export function seasonOf(date: string): { season: SeasonId; scene: SceneId } {
  const [month, day] = [Number(date.slice(5, 7)), Number(date.slice(8, 10))];
  const season = SEASON_OF_MONTH[month - 1]!;
  return { season, scene: special(date, month, day) ?? season };
}

function special(date: string, month: number, day: number): SceneId | undefined {
  if (month === 9) {
    // The week, from Monday to Sunday, of the third Saturday.
    const first = new Date(`${date.slice(0, 7)}-01T00:00:00Z`).getUTCDay();
    const saturday = 15 + ((6 - first + 7) % 7);
    return day >= saturday - 5 && day <= saturday + 1 ? "love" : undefined;
  }
  if (month === 10) return day >= 25 ? "halloween" : undefined;
  if (month === 12) return day === 7 || day === 8 ? "candles" : day >= 9 && day <= 25 ? "christmas" : day === 31 ? "fireworks" : undefined;
  return month === 1 && day === 1 ? "fireworks" : undefined;
}
