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
  tubes: string[];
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
  feel: "calm" | "bouncy" | "dry" | "spark" | "smooth";
  figures: "sans" | "dots";
  /** What the chosen option has behind. */
  chosen: "ink" | "fill" | "tube";
  /** Whether what can be touched has an outline, a soft color or is glass. */
  controls: "line" | "soft" | "glass";
  /** Whether what goes together is only separated, or has an outline, a soft color, a lit edge or is glass. */
  cards: "plain" | "line" | "soft" | "lit" | "glass";
  /** Space between the dots of the background. */
  grid: number;
  chart: { kind: "bars" | "round" | "dots" | "lit" | "glass"; stroke: number; corner: number };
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
      "soft": [],
      "tubes": []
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
      "soft": [],
      "tubes": []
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
      ],
      "tubes": []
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
      ],
      "tubes": []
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
      "soft": [],
      "tubes": []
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
      "soft": [],
      "tubes": []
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
  },
  {
    "id": "neon",
    "name": "Neón",
    "light": {
      "paper": "#fbfbff",
      "sheet": "#ffffff",
      "ink": "#15151f",
      "muted": "#575a70",
      "rule": "#dcdde8",
      "border": "#74788f",
      "track": "#ececf5",
      "accent": "#00738a",
      "onAccent": "#ffffff",
      "fill": "#00738a",
      "onFill": "#ffffff",
      "alert": "#b2351b",
      "inflow": "#3f6b00",
      "bar": "#00738a",
      "line": "#00738a",
      "income": "#4a7a00",
      "spend": "#c1108c",
      "hues": [
        "#c1108c",
        "#00738a",
        "#4a7a00",
        "#6a3de8",
        "#a35a00",
        "#1a6bd0",
        "#c9382f",
        "#0b7f5f"
      ],
      "onHue": "#ffffff",
      "soft": [],
      "tubes": [
        "#00738a",
        "#c1108c",
        "#447100",
        "#6a3de8"
      ]
    },
    "dark": {
      "paper": "#0c0c15",
      "sheet": "#11111d",
      "ink": "#f3f4fb",
      "muted": "#abaec4",
      "rule": "#2c2d3f",
      "border": "#74788f",
      "track": "#1f2032",
      "accent": "#2ee6ea",
      "onAccent": "#04191b",
      "fill": "#2ee6ea",
      "onFill": "#04191b",
      "alert": "#ff9166",
      "inflow": "#b9f53f",
      "bar": "#2ee6ea",
      "line": "#2ee6ea",
      "income": "#b9f53f",
      "spend": "#ff5bd9",
      "hues": [
        "#ff5bd9",
        "#2ee6ea",
        "#b9f53f",
        "#a58bff",
        "#ffb347",
        "#5ab0ff",
        "#ff7d6e",
        "#3df0a5"
      ],
      "onHue": "#0c0c15",
      "soft": [],
      "tubes": [
        "#2ee6ea",
        "#ff5bd9",
        "#b9f53f",
        "#a58bff"
      ]
    },
    "style": {
      "corners": {
        "small": 5,
        "control": 14,
        "button": 14,
        "segment": 14,
        "chip": 12,
        "badge": 12,
        "bubble": 16,
        "card": 16,
        "sheet": 20,
        "bar": 0
      },
      "border": 1.5,
      "shadow": 0,
      "surface": 1,
      "blur": 0,
      "glow": 14,
      "pace": 0.85,
      "feel": "spark",
      "figures": "sans",
      "chosen": "tube",
      "controls": "line",
      "cards": "lit",
      "grid": 0,
      "chart": {
        "kind": "lit",
        "stroke": 2.5,
        "corner": 4
      }
    }
  },
  {
    "id": "glass",
    "name": "Cristal",
    "light": {
      "paper": "#edf1fb",
      "sheet": "#ffffff",
      "ink": "#191d30",
      "muted": "#474d69",
      "rule": "#cdd4e8",
      "border": "#676e8d",
      "track": "#dde4f6",
      "accent": "#3141b8",
      "onAccent": "#ffffff",
      "fill": "#3a4bc9",
      "onFill": "#ffffff",
      "alert": "#96220f",
      "inflow": "#0c5843",
      "bar": "#3a4bc9",
      "line": "#3a4bc9",
      "income": "#13735a",
      "spend": "#b5402f",
      "hues": [
        "#3a4bc9",
        "#b03a75",
        "#13735a",
        "#8a5a00",
        "#6b3fc0",
        "#0a6f94",
        "#ad4520",
        "#4f6b14"
      ],
      "onHue": "#ffffff",
      "soft": [
        "#a9c9ff",
        "#ffc4de",
        "#b4ecd8",
        "#d9c6ff"
      ],
      "tubes": []
    },
    "dark": {
      "paper": "#0f1220",
      "sheet": "#12152a",
      "ink": "#f5f7ff",
      "muted": "#cfd4e8",
      "rule": "#343a58",
      "border": "#a0a6c4",
      "track": "#262c48",
      "accent": "#b3c0ff",
      "onAccent": "#12163a",
      "fill": "#b3c0ff",
      "onFill": "#12163a",
      "alert": "#ffb1a3",
      "inflow": "#8fe8c8",
      "bar": "#b3c0ff",
      "line": "#b3c0ff",
      "income": "#8debca",
      "spend": "#ff947b",
      "hues": [
        "#b3c0ff",
        "#ff9fcb",
        "#7fe0bd",
        "#f0c674",
        "#c9a8ff",
        "#8bd3f5",
        "#ffb08f",
        "#c3dc83"
      ],
      "onHue": "#12163a",
      "soft": [
        "#20407f",
        "#5f255a",
        "#10514d",
        "#3a2c82"
      ],
      "tubes": []
    },
    "style": {
      "corners": {
        "small": 8,
        "control": 18,
        "button": 20,
        "segment": 20,
        "chip": 18,
        "badge": 14,
        "bubble": 22,
        "card": 24,
        "sheet": 28,
        "bar": 26
      },
      "border": 1,
      "shadow": 24,
      "surface": 0.62,
      "blur": 18,
      "glow": 0,
      "pace": 1,
      "feel": "smooth",
      "figures": "sans",
      "chosen": "fill",
      "controls": "glass",
      "cards": "glass",
      "grid": 0,
      "chart": {
        "kind": "glass",
        "stroke": 2.5,
        "corner": 6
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
