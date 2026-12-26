// Made by web/scripts/themes.ts from themes/. Change it there.
export type Mode = "light" | "dark";
export type Both<T> = { light: T; dark: T };
export type SeasonId = "winter" | "spring" | "summer" | "autumn";
/** What there is to see on a day: its season, or a special date. */
export type SceneId = "winter" | "spring" | "summer" | "autumn" | "love" | "halloween" | "candles" | "christmas" | "fireworks";
/** Of the adornments. What is `soft` may pass behind a text; the rest is only where there is none. */
export type AdornmentColors = { soft: string[]; strong: string[]; wood: string; flame: string };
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
export type Theme = { id: string; name: string; light: Palette; dark: Palette; adornments: Both<AdornmentColors>; style: Style; /** Only the one that changes with the date. */ season?: SeasonId };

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
    "adornments": {
      "light": {
        "soft": [
          "#ffffff",
          "#dbe5dc"
        ],
        "strong": [
          "#d9518b",
          "#d99a16",
          "#2f8a63",
          "#5a5cc4"
        ],
        "wood": "#74877c",
        "flame": "#ffb52e"
      },
      "dark": {
        "soft": [
          "#345046",
          "#33435a"
        ],
        "strong": [
          "#e87aa5",
          "#e0ac4a",
          "#5cc496",
          "#a5a8f5"
        ],
        "wood": "#7f978a",
        "flame": "#ffb52e"
      }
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
    "adornments": {
      "light": {
        "soft": [
          "#fbdde4",
          "#e6defa"
        ],
        "strong": [
          "#e79ab5",
          "#efc25f",
          "#7cc3a1",
          "#a794e0"
        ],
        "wood": "#a58a78",
        "flame": "#ffb52e"
      },
      "dark": {
        "soft": [
          "#472f3b",
          "#3a3152"
        ],
        "strong": [
          "#d98aa6",
          "#d9b05c",
          "#6cc79d",
          "#b09bea"
        ],
        "wood": "#8d7566",
        "flame": "#ffb52e"
      }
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
    "adornments": {
      "light": {
        "soft": [
          "#ececec",
          "#e2e2e2"
        ],
        "strong": [
          "#c4122c",
          "#0b0b0b",
          "#7a7a7a",
          "#bdbdbd"
        ],
        "wood": "#7a7a7a",
        "flame": "#c4122c"
      },
      "dark": {
        "soft": [
          "#2b2b2b",
          "#222222"
        ],
        "strong": [
          "#ff5257",
          "#ffffff",
          "#8a8a8a",
          "#5c5c5c"
        ],
        "wood": "#8a8a8a",
        "flame": "#ff5257"
      }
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
    "adornments": {
      "light": {
        "soft": [
          "#dff3f6",
          "#ece4fb"
        ],
        "strong": [
          "#c1108c",
          "#e08a00",
          "#4a7a00",
          "#00738a"
        ],
        "wood": "#74788f",
        "flame": "#ffb52e"
      },
      "dark": {
        "soft": [
          "#1d3a4d",
          "#2b2550"
        ],
        "strong": [
          "#ff5bd9",
          "#ffb347",
          "#b9f53f",
          "#2ee6ea"
        ],
        "wood": "#74788f",
        "flame": "#ffb52e"
      }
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
    "adornments": {
      "light": {
        "soft": [
          "#ffffff",
          "#dfe6ff"
        ],
        "strong": [
          "#e879ae",
          "#e0a63a",
          "#3fae8c",
          "#6b7be0"
        ],
        "wood": "#8a91b0",
        "flame": "#ffb52e"
      },
      "dark": {
        "soft": [
          "#30406a",
          "#2a3358"
        ],
        "strong": [
          "#ff9fcb",
          "#f0c674",
          "#7fe0bd",
          "#b3c0ff"
        ],
        "wood": "#a0a6c4",
        "flame": "#ffb52e"
      }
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
  },
  {
    "id": "seasons",
    "name": "Estaciones",
    "light": {
      "paper": "#e6eef7",
      "sheet": "#fafcff",
      "ink": "#14233a",
      "muted": "#475870",
      "rule": "#c3d0e0",
      "border": "#6d819b",
      "track": "#d5dfec",
      "accent": "#1f5c99",
      "onAccent": "#ffffff",
      "fill": "#1f5c99",
      "onFill": "#ffffff",
      "alert": "#a3261b",
      "inflow": "#006e64",
      "bar": "#1f5c99",
      "line": "#1f5c99",
      "income": "#0f6e5d",
      "spend": "#ac4b84",
      "hues": [
        "#257de0",
        "#d9561a",
        "#009077",
        "#a87400",
        "#d54e88",
        "#008a17",
        "#6a4ce2",
        "#d93a3c"
      ],
      "onHue": "#ffffff",
      "soft": [],
      "tubes": []
    },
    "dark": {
      "paper": "#14202f",
      "sheet": "#1d2c3f",
      "ink": "#eef4fb",
      "muted": "#b6c6d9",
      "rule": "#34475f",
      "border": "#7e94ae",
      "track": "#243346",
      "accent": "#a9d0ff",
      "onAccent": "#0c2340",
      "fill": "#a9d0ff",
      "onFill": "#0c2340",
      "alert": "#ffb3a6",
      "inflow": "#5cc4b4",
      "bar": "#a9d0ff",
      "line": "#a9d0ff",
      "income": "#52baab",
      "spend": "#ffbbcf",
      "hues": [
        "#3c94f6",
        "#ec6b2a",
        "#00a888",
        "#d28e05",
        "#f25c99",
        "#0aac23",
        "#9887ef",
        "#ef6566"
      ],
      "onHue": "#13241d",
      "soft": [],
      "tubes": []
    },
    "adornments": {
      "light": {
        "soft": [
          "#ffffff",
          "#d3e2f2"
        ],
        "strong": [
          "#d0342c",
          "#e0a100",
          "#2c8a4b",
          "#2f6fd0"
        ],
        "wood": "#6d819b",
        "flame": "#ffb52e"
      },
      "dark": {
        "soft": [
          "#33475f",
          "#283a50"
        ],
        "strong": [
          "#ff6b5e",
          "#ffcf5c",
          "#5fd68a",
          "#7db4ff"
        ],
        "wood": "#7d92ac",
        "flame": "#ffb52e"
      }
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
      "cards": "line",
      "grid": 0,
      "chart": {
        "kind": "bars",
        "stroke": 2,
        "corner": 3
      }
    },
    "season": "winter"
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

export const SEASONS: Record<SeasonId, Both<Palette>> = {
  "winter": {
    "light": {
      "paper": "#e6eef7",
      "sheet": "#fafcff",
      "ink": "#14233a",
      "muted": "#475870",
      "rule": "#c3d0e0",
      "border": "#6d819b",
      "track": "#d5dfec",
      "accent": "#1f5c99",
      "onAccent": "#ffffff",
      "fill": "#1f5c99",
      "onFill": "#ffffff",
      "alert": "#a3261b",
      "inflow": "#006e64",
      "bar": "#1f5c99",
      "line": "#1f5c99",
      "income": "#0f6e5d",
      "spend": "#ac4b84",
      "hues": [
        "#257de0",
        "#d9561a",
        "#009077",
        "#a87400",
        "#d54e88",
        "#008a17",
        "#6a4ce2",
        "#d93a3c"
      ],
      "onHue": "#ffffff",
      "soft": [],
      "tubes": []
    },
    "dark": {
      "paper": "#14202f",
      "sheet": "#1d2c3f",
      "ink": "#eef4fb",
      "muted": "#b6c6d9",
      "rule": "#34475f",
      "border": "#7e94ae",
      "track": "#243346",
      "accent": "#a9d0ff",
      "onAccent": "#0c2340",
      "fill": "#a9d0ff",
      "onFill": "#0c2340",
      "alert": "#ffb3a6",
      "inflow": "#5cc4b4",
      "bar": "#a9d0ff",
      "line": "#a9d0ff",
      "income": "#52baab",
      "spend": "#ffbbcf",
      "hues": [
        "#3c94f6",
        "#ec6b2a",
        "#00a888",
        "#d28e05",
        "#f25c99",
        "#0aac23",
        "#9887ef",
        "#ef6566"
      ],
      "onHue": "#13241d",
      "soft": [],
      "tubes": []
    }
  },
  "spring": {
    "light": {
      "paper": "#f1f6ea",
      "sheet": "#fdfefa",
      "ink": "#22301f",
      "muted": "#52604c",
      "rule": "#cfdbc3",
      "border": "#6c7d61",
      "track": "#e0e9d7",
      "accent": "#a13468",
      "onAccent": "#ffffff",
      "fill": "#a13468",
      "onFill": "#ffffff",
      "alert": "#a3261b",
      "inflow": "#196b2a",
      "bar": "#a13468",
      "line": "#a13468",
      "income": "#2f7d3b",
      "spend": "#c04d7d",
      "hues": [
        "#1f78db",
        "#d04e0b",
        "#008971",
        "#a16f00",
        "#cd4681",
        "#008a17",
        "#6a4ce2",
        "#d93a3c"
      ],
      "onHue": "#ffffff",
      "soft": [],
      "tubes": []
    },
    "dark": {
      "paper": "#1c2a20",
      "sheet": "#26372b",
      "ink": "#f0f6ec",
      "muted": "#b9c9b5",
      "rule": "#3c5242",
      "border": "#82987f",
      "track": "#2c3d30",
      "accent": "#ffb7d0",
      "onAccent": "#451329",
      "fill": "#ffb7d0",
      "onFill": "#451329",
      "alert": "#ffb3a6",
      "inflow": "#7ccb84",
      "bar": "#ffb7d0",
      "line": "#ffb7d0",
      "income": "#7ccb84",
      "spend": "#eb90bc",
      "hues": [
        "#338ced",
        "#e76624",
        "#00a888",
        "#d28e05",
        "#e95491",
        "#0aac23",
        "#9887ef",
        "#eb6263"
      ],
      "onHue": "#13241d",
      "soft": [],
      "tubes": []
    }
  },
  "summer": {
    "light": {
      "paper": "#fdf5e3",
      "sheet": "#fffdf7",
      "ink": "#2b2615",
      "muted": "#62593f",
      "rule": "#e6d9ba",
      "border": "#8c7f5e",
      "track": "#f1e7ce",
      "accent": "#0b6c86",
      "onAccent": "#ffffff",
      "fill": "#0b6c86",
      "onFill": "#ffffff",
      "alert": "#a3261b",
      "inflow": "#006f76",
      "bar": "#0b6c86",
      "line": "#0b6c86",
      "income": "#0f7f86",
      "spend": "#c9591f",
      "hues": [
        "#257de0",
        "#d9561a",
        "#009179",
        "#a87400",
        "#d74f89",
        "#008a17",
        "#6a4ce2",
        "#d93a3c"
      ],
      "onHue": "#ffffff",
      "soft": [],
      "tubes": []
    },
    "dark": {
      "paper": "#10283a",
      "sheet": "#18354a",
      "ink": "#f4f7f2",
      "muted": "#b4c8d2",
      "rule": "#2f5067",
      "border": "#7898a9",
      "track": "#1e3c50",
      "accent": "#ffd27a",
      "onAccent": "#3a2600",
      "fill": "#ffd27a",
      "onFill": "#3a2600",
      "alert": "#ffb3a6",
      "inflow": "#5cc9d0",
      "bar": "#ffd27a",
      "line": "#ffd27a",
      "income": "#5cc9d0",
      "spend": "#f59a63",
      "hues": [
        "#378ff0",
        "#e96826",
        "#00a888",
        "#d28e05",
        "#ed5794",
        "#0aac23",
        "#9887ef",
        "#eb6263"
      ],
      "onHue": "#13241d",
      "soft": [],
      "tubes": []
    }
  },
  "autumn": {
    "light": {
      "paper": "#f8efe2",
      "sheet": "#fffbf5",
      "ink": "#33231a",
      "muted": "#6a5546",
      "rule": "#e3d2bc",
      "border": "#8c735b",
      "track": "#eee0cf",
      "accent": "#9a3d12",
      "onAccent": "#ffffff",
      "fill": "#9a3d12",
      "onFill": "#ffffff",
      "alert": "#a80f3a",
      "inflow": "#506408",
      "bar": "#9a3d12",
      "line": "#9a3d12",
      "income": "#425400",
      "spend": "#c05417",
      "hues": [
        "#1f78db",
        "#ce4c07",
        "#008770",
        "#9f6d00",
        "#cb447f",
        "#008a17",
        "#6a4ce2",
        "#d93a3c"
      ],
      "onHue": "#ffffff",
      "soft": [],
      "tubes": []
    },
    "dark": {
      "paper": "#2a1e18",
      "sheet": "#382922",
      "ink": "#faf1e7",
      "muted": "#d0bbaa",
      "rule": "#523d31",
      "border": "#a08670",
      "track": "#3d2d24",
      "accent": "#ffbe85",
      "onAccent": "#42200a",
      "fill": "#ffbe85",
      "onFill": "#42200a",
      "alert": "#ff9db0",
      "inflow": "#b3c665",
      "bar": "#ffbe85",
      "line": "#ffbe85",
      "income": "#b3c665",
      "spend": "#e58342",
      "hues": [
        "#338ced",
        "#e76624",
        "#00a888",
        "#d28e05",
        "#e6508e",
        "#0aac23",
        "#9887ef",
        "#eb6263"
      ],
      "onHue": "#13241d",
      "soft": [],
      "tubes": []
    }
  }
};

export const SCENE_NAME: Record<SceneId, string> = {
  "winter": "Invierno",
  "spring": "Primavera",
  "summer": "Verano",
  "autumn": "Otoño",
  "love": "Amor y Amistad",
  "halloween": "Halloween",
  "candles": "Velitas",
  "christmas": "Navidad",
  "fireworks": "Año Nuevo"
};

/** What each one draws that takes room on the page: it has to be known before its drawings arrive. */
export const SCENE_HAS: Record<SceneId, string> = {
  "winter": "",
  "spring": "corner",
  "summer": "corner ground",
  "autumn": "ground",
  "love": "corner",
  "halloween": "corner ground",
  "candles": "corner ground",
  "christmas": "edge",
  "fireworks": "corner ground"
};

export const SCENE_COLORS: Record<SceneId, Both<AdornmentColors>> = {
  "winter": {
    "light": {
      "soft": [
        "#ffffff",
        "#d3e2f2"
      ],
      "strong": [
        "#d0342c",
        "#e0a100",
        "#2c8a4b",
        "#2f6fd0"
      ],
      "wood": "#6d819b",
      "flame": "#ffb52e"
    },
    "dark": {
      "soft": [
        "#33475f",
        "#283a50"
      ],
      "strong": [
        "#ff6b5e",
        "#ffcf5c",
        "#5fd68a",
        "#7db4ff"
      ],
      "wood": "#7d92ac",
      "flame": "#ffb52e"
    }
  },
  "spring": {
    "light": {
      "soft": [
        "#fbdbe6",
        "#f6cbdb"
      ],
      "strong": [
        "#f09dbb",
        "#e0b04a",
        "#7fb37a",
        "#a58fd0"
      ],
      "wood": "#8b6b52",
      "flame": "#ffb52e"
    },
    "dark": {
      "soft": [
        "#4d3a45",
        "#42343d"
      ],
      "strong": [
        "#c97797",
        "#c9a45a",
        "#6fa671",
        "#8f7fc0"
      ],
      "wood": "#7d6352",
      "flame": "#ffb52e"
    }
  },
  "summer": {
    "light": {
      "soft": [
        "#ffe6a3",
        "#c8e9ec"
      ],
      "strong": [
        "#f0815a",
        "#ffc53d",
        "#4bb0bf",
        "#7ecbd4"
      ],
      "wood": "#8c7f5e",
      "flame": "#ffb52e"
    },
    "dark": {
      "soft": [
        "#27465a",
        "#1e4358"
      ],
      "strong": [
        "#d9764f",
        "#f2b544",
        "#22566d",
        "#2c6f86"
      ],
      "wood": "#7898a9",
      "flame": "#ffb52e"
    }
  },
  "autumn": {
    "light": {
      "soft": [
        "#f6d9b4",
        "#f2cfae"
      ],
      "strong": [
        "#d9772b",
        "#b8452a",
        "#d9a32b",
        "#8a5a3c"
      ],
      "wood": "#927961",
      "flame": "#ffb52e"
    },
    "dark": {
      "soft": [
        "#53382a",
        "#4a3226"
      ],
      "strong": [
        "#d4752f",
        "#a8472f",
        "#c99a35",
        "#8a5f45"
      ],
      "wood": "#a08670",
      "flame": "#ffb52e"
    }
  },
  "love": {
    "light": {
      "soft": [
        "#f9d3d0",
        "#f7dcd2"
      ],
      "strong": [
        "#c93a50",
        "#d9a32b",
        "#5f7420",
        "#8a5a3c"
      ],
      "wood": "#927961",
      "flame": "#ffb52e"
    },
    "dark": {
      "soft": [
        "#5a3034",
        "#4d2c2c"
      ],
      "strong": [
        "#e2606e",
        "#c99a35",
        "#b3c665",
        "#8a5f45"
      ],
      "wood": "#a08670",
      "flame": "#ffb52e"
    }
  },
  "halloween": {
    "light": {
      "soft": [
        "#e9d8c6",
        "#e9d8c6"
      ],
      "strong": [
        "#c96a1c",
        "#e8852f",
        "#5f7420",
        "#4a3558"
      ],
      "wood": "#927961",
      "flame": "#ffb52e"
    },
    "dark": {
      "soft": [
        "#46332a",
        "#46332a"
      ],
      "strong": [
        "#bd6520",
        "#e8852f",
        "#b3c665",
        "#8d6f9c"
      ],
      "wood": "#a08670",
      "flame": "#ffb52e"
    }
  },
  "candles": {
    "light": {
      "soft": [
        "#ffffff",
        "#d3e2f2"
      ],
      "strong": [
        "#c8402f",
        "#f7ecd6",
        "#2c8a4b",
        "#3f7cc0"
      ],
      "wood": "#6d819b",
      "flame": "#ffb52e"
    },
    "dark": {
      "soft": [
        "#33475f",
        "#283a50"
      ],
      "strong": [
        "#e36a5c",
        "#f3e6d0",
        "#5fd68a",
        "#6fa8e0"
      ],
      "wood": "#7d92ac",
      "flame": "#ffb52e"
    }
  },
  "christmas": {
    "light": {
      "soft": [
        "#ffffff",
        "#d3e2f2"
      ],
      "strong": [
        "#d0342c",
        "#e0a100",
        "#2c8a4b",
        "#2f6fd0"
      ],
      "wood": "#6d819b",
      "flame": "#ffb52e"
    },
    "dark": {
      "soft": [
        "#33475f",
        "#283a50"
      ],
      "strong": [
        "#ff6b5e",
        "#ffcf5c",
        "#5fd68a",
        "#7db4ff"
      ],
      "wood": "#7d92ac",
      "flame": "#ffb52e"
    }
  },
  "fireworks": {
    "light": {
      "soft": [
        "#ffffff",
        "#d3e2f2"
      ],
      "strong": [
        "#d0342c",
        "#e0a100",
        "#2c8a4b",
        "#2f6fd0"
      ],
      "wood": "#6d819b",
      "flame": "#ffb52e"
    },
    "dark": {
      "soft": [
        "#33475f",
        "#283a50"
      ],
      "strong": [
        "#ff6b5e",
        "#ffcf5c",
        "#5fd68a",
        "#7db4ff"
      ],
      "wood": "#7d92ac",
      "flame": "#ffb52e"
    }
  }
};
