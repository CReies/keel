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
  fill: string;
  onFill: string;
  alert: string;
  inflow: string;
  bar: string;
  line: string;
  income: string;
  spend: string;
  hues: string[];
  onHue: string;
  soft: string[];
};
export type Style = {
  corners: { small: number; control: number; button: number; segment: number; chip: number; badge: number; bubble: number; card: number; sheet: number; bar: number };
  border: number;
  shadow: number;
  surface: number;
  blur: number;
  glow: number;
  pace: number;
  /** How it moves and vibrates. */
  feel: "calm" | "bouncy" | "dry";
  figures: "sans" | "dots";
  /** What the chosen option has behind. */
  chosen: "ink" | "fill";
  /** Whether what can be touched has an outline or a soft color. */
  controls: "line" | "soft";
  /** Whether what goes together is only separated, has an outline or a soft color. */
  cards: "plain" | "line" | "soft";
  /** Space between the dots of the background. */
  grid: number;
  chart: { kind: "bars" | "round" | "dots"; stroke: number; corner: number };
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
      "fill": "#3a3ca6",
      "onFill": "#ffffff",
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
      "onHue": "#ffffff",
      "soft": []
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
      "fill": "#c2c5ff",
      "onFill": "#171a4d",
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
      "onHue": "#13241d",
      "soft": []
    },
    "style": {
      "corners": {
        "small": 3,
        "control": 6,
        "button": 6,
        "segment": 6,
        "chip": 24,
        "badge": 99,
        "bubble": 10,
        "card": 12,
        "sheet": 14,
        "bar": 0
      },
      "border": 1,
      "shadow": 0,
      "surface": 1,
      "blur": 0,
      "glow": 0,
      "pace": 1,
      "feel": "calm",
      "figures": "sans",
      "chosen": "ink",
      "controls": "line",
      "cards": "plain",
      "grid": 0,
      "chart": {
        "kind": "bars",
        "stroke": 2,
        "corner": 3
      }
    }
  },
  {
    "id": "pastel",
    "name": "Pastel",
    "light": {
      "paper": "#fbf5ec",
      "sheet": "#fffdf9",
      "ink": "#2f2738",
      "muted": "#665b70",
      "rule": "#e9dfd3",
      "border": "#8f8399",
      "track": "#e6defa",
      "accent": "#6a489f",
      "onAccent": "#ffffff",
      "fill": "#d3c1f7",
      "onFill": "#2f2738",
      "alert": "#a3261b",
      "inflow": "#1f6446",
      "bar": "#6a489f",
      "line": "#6a489f",
      "income": "#2f8a63",
      "spend": "#bb6034",
      "hues": [
        "#c2663a",
        "#7f66c4",
        "#2f87a3",
        "#a27418",
        "#c75a80",
        "#2f8a63",
        "#4f78c4",
        "#c25450"
      ],
      "onHue": "#ffffff",
      "soft": [
        "#e6defa",
        "#d3eee0",
        "#faecc0",
        "#d5e7f9",
        "#fbdde4",
        "#fde2d1"
      ]
    },
    "dark": {
      "paper": "#211d2a",
      "sheet": "#2c2737",
      "ink": "#f5eff8",
      "muted": "#bdb1c8",
      "rule": "#3e374b",
      "border": "#8d8199",
      "track": "#3a3152",
      "accent": "#d3c1f7",
      "onAccent": "#2a2036",
      "fill": "#cdb8f5",
      "onFill": "#2a2036",
      "alert": "#ffb3a6",
      "inflow": "#9fd4bb",
      "bar": "#d3c1f7",
      "line": "#d3c1f7",
      "income": "#5fc8aa",
      "spend": "#eb9f78",
      "hues": [
        "#eb9f78",
        "#b09bea",
        "#76bdd6",
        "#d9b05c",
        "#ea93b0",
        "#6cc79d",
        "#8fb0ec",
        "#ea918c"
      ],
      "onHue": "#211d2a",
      "soft": [
        "#3a3152",
        "#29403a",
        "#423a26",
        "#2a3a4e",
        "#472f3b",
        "#46332c"
      ]
    },
    "style": {
      "corners": {
        "small": 8,
        "control": 20,
        "button": 26,
        "segment": 22,
        "chip": 24,
        "badge": 16,
        "bubble": 22,
        "card": 28,
        "sheet": 28,
        "bar": 28
      },
      "border": 1,
      "shadow": 0,
      "surface": 1,
      "blur": 0,
      "glow": 0,
      "pace": 1.15,
      "feel": "bouncy",
      "figures": "sans",
      "chosen": "fill",
      "controls": "soft",
      "cards": "soft",
      "grid": 0,
      "chart": {
        "kind": "round",
        "stroke": 3,
        "corner": 8
      }
    }
  },
  {
    "id": "dots",
    "name": "Puntos",
    "light": {
      "paper": "#ffffff",
      "sheet": "#ffffff",
      "ink": "#0b0b0b",
      "muted": "#5c5c5c",
      "rule": "#d5d5d5",
      "border": "#7a7a7a",
      "track": "#ececec",
      "accent": "#c4122c",
      "onAccent": "#ffffff",
      "fill": "#c4122c",
      "onFill": "#ffffff",
      "alert": "#c4122c",
      "inflow": "#0b0b0b",
      "bar": "#0b0b0b",
      "line": "#0b0b0b",
      "income": "#0b0b0b",
      "spend": "#0b0b0b",
      "hues": [
        "#c4122c",
        "#0b0b0b",
        "#0b0b0b",
        "#7a7a7a",
        "#7a7a7a",
        "#c4122c",
        "#0b0b0b",
        "#c4122c"
      ],
      "onHue": "#ffffff",
      "soft": []
    },
    "dark": {
      "paper": "#000000",
      "sheet": "#000000",
      "ink": "#ffffff",
      "muted": "#adadad",
      "rule": "#333333",
      "border": "#8a8a8a",
      "track": "#1f1f1f",
      "accent": "#ff5257",
      "onAccent": "#000000",
      "fill": "#ff5257",
      "onFill": "#000000",
      "alert": "#ff5257",
      "inflow": "#ffffff",
      "bar": "#ffffff",
      "line": "#ffffff",
      "income": "#ffffff",
      "spend": "#ffffff",
      "hues": [
        "#ff5257",
        "#ffffff",
        "#ffffff",
        "#8a8a8a",
        "#8a8a8a",
        "#ff5257",
        "#ffffff",
        "#ff5257"
      ],
      "onHue": "#000000",
      "soft": []
    },
    "style": {
      "corners": {
        "small": 6,
        "control": 26,
        "button": 99,
        "segment": 99,
        "chip": 24,
        "badge": 99,
        "bubble": 18,
        "card": 18,
        "sheet": 26,
        "bar": 0
      },
      "border": 1,
      "shadow": 0,
      "surface": 1,
      "blur": 0,
      "glow": 0,
      "pace": 0.6,
      "feel": "dry",
      "figures": "dots",
      "chosen": "ink",
      "controls": "line",
      "cards": "line",
      "grid": 14,
      "chart": {
        "kind": "dots",
        "stroke": 4,
        "corner": 0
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
