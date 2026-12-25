// Made by web/scripts/themes.ts from themes/. Change it there.
export type Mode = "light" | "dark";
/** Chosen by a person for a theme: the name of a suggestion or `#rrggbb`. */
export type Colors = { accent?: string; paper?: string; chart?: string };
export type Suggestion = { id: string; name: string; light: string; dark: string };
export type Palette = {
  paper: string;
  sheet: string;
  ink: string;
  muted: string;
  rule: string;
  border: string;
  track: string;
  accent: string;
  onAccent: string;
  alert: string;
  inflow: string;
  bar: string;
  line: string;
  income: string;
  spend: string;
  hues: string[];
  onHue: string;
};
export type Style = {
  corners: { small: number; control: number; bubble: number; card: number; sheet: number };
  border: number;
  shadow: number;
  surface: number;
  blur: number;
  glow: number;
  pace: number;
  figures: "sans";
  chart: { stroke: number; corner: number };
};
export type Theme = { id: string; name: string; light: Palette; dark: Palette; style: Style };

/** The first one is the one of whoever has not chosen. */
export const THEMES: [Theme, ...Theme[]] = [
  {
    "id": "keel",
    "name": "Keel",
    "light": {
      "paper": "#edf2ec",
      "sheet": "#f8faf7",
      "ink": "#13241d",
      "muted": "#4c5e55",
      "rule": "#c2cfc5",
      "border": "#74877c",
      "track": "#d6e0d8",
      "accent": "#3a3ca6",
      "onAccent": "#ffffff",
      "alert": "#a3261b",
      "inflow": "#1f6446",
      "bar": "#2f6b52",
      "line": "#13241d",
      "income": "#1c7a52",
      "spend": "#bb6f12",
      "hues": [
        "#257de0",
        "#d9561a",
        "#00937a",
        "#a87400",
        "#d9518b",
        "#008a17",
        "#6a4ce2",
        "#d93a3c"
      ],
      "onHue": "#ffffff"
    },
    "dark": {
      "paper": "#1c2f28",
      "sheet": "#243a32",
      "ink": "#eff4eb",
      "muted": "#afc0b6",
      "rule": "#3b5348",
      "border": "#7f978a",
      "track": "#2d443b",
      "accent": "#c2c5ff",
      "onAccent": "#171a4d",
      "alert": "#ffb3a6",
      "inflow": "#9fd4bb",
      "bar": "#8fc1a9",
      "line": "#eff4eb",
      "income": "#36a378",
      "spend": "#c9822a",
      "hues": [
        "#338ced",
        "#e76624",
        "#00a888",
        "#d28e05",
        "#e24d8b",
        "#0aac23",
        "#9887ef",
        "#eb6263"
      ],
      "onHue": "#13241d"
    },
    "style": {
      "corners": {
        "small": 3,
        "control": 6,
        "bubble": 10,
        "card": 12,
        "sheet": 14
      },
      "border": 1,
      "shadow": 0,
      "surface": 1,
      "blur": 0,
      "glow": 0,
      "pace": 1,
      "figures": "sans",
      "chart": {
        "stroke": 2,
        "corner": 3
      }
    }
  }
];

export const SUGGESTIONS: Record<keyof Colors, Suggestion[]> = {
  "accent": [
    {
      "id": "blue",
      "name": "Azul",
      "light": "#1f5a96",
      "dark": "#a3cdfa"
    },
    {
      "id": "teal",
      "name": "Petróleo",
      "light": "#0f5f6e",
      "dark": "#8fd6e4"
    },
    {
      "id": "plum",
      "name": "Ciruela",
      "light": "#86306f",
      "dark": "#e8b3ee"
    },
    {
      "id": "graphite",
      "name": "Grafito",
      "light": "#3d4a45",
      "dark": "#d3ddd7"
    }
  ],
  "paper": [
    {
      "id": "mist",
      "name": "Niebla",
      "light": "#eef1f6",
      "dark": "#1d2733"
    },
    {
      "id": "sand",
      "name": "Arena",
      "light": "#f5efe4",
      "dark": "#2e271d"
    },
    {
      "id": "rose",
      "name": "Rosa",
      "light": "#f7ecef",
      "dark": "#33212a"
    },
    {
      "id": "plain",
      "name": "Neutro",
      "light": "#fafafa",
      "dark": "#000000"
    }
  ],
  "chart": [
    {
      "id": "blue",
      "name": "Azul",
      "light": "#2a66a8",
      "dark": "#7fb6f0"
    },
    {
      "id": "plum",
      "name": "Ciruela",
      "light": "#93407d",
      "dark": "#dd97c6"
    },
    {
      "id": "copper",
      "name": "Cobre",
      "light": "#8f5526",
      "dark": "#dba878"
    },
    {
      "id": "graphite",
      "name": "Grafito",
      "light": "#56645e",
      "dark": "#b9c6bf"
    }
  ]
};
