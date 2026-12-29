/** What goes in the place of each `{name}`. */
export type Values = Record<string, string | number>;

const HOLE = /\{(\w+)\}/g;

export const fill = (text: string, values: Values) => text.replace(HOLE, (hole, name: string) => String(values[name] ?? hole));

/** The text in pieces: the odd ones are the names of the holes. */
export const pieces = (text: string) => text.split(HOLE);
