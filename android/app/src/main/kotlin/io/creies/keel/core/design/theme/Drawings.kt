// Made by web/scripts/themes.ts from themes/. Change it there.
package io.creies.keel.core.design.theme

enum class Shape { Dot, Flake, Petal, Leaf, Heart, Bat }

fun piecesOf(shape: Shape): List<Piece> = when (shape) {
    Shape.Dot -> listOf(
        Piece("M-1 0A1 1 0 1 0 1 0A1 1 0 1 0 -1 0Z", Dye.Own),
    )
    Shape.Flake -> listOf(
        Piece("M0 -9L0 9M-3 -6.5L0 -4L3 -6.5M-3 6.5L0 4L3 6.5M7.79 -4.5L-7.79 4.5M4.13 -5.85L3.46 -2L7.13 -0.65M-7.13 0.65L-3.46 2L-4.13 5.85M7.79 4.5L-7.79 -4.5M7.13 0.65L3.46 2L4.13 5.85M-4.13 -5.85L-3.46 -2L-7.13 -0.65", Dye.Own, stroke = 1.5f),
    )
    Shape.Petal -> listOf(
        Piece("M0 -9C6 -6 7 3 0 9C-7 3 -6 -6 0 -9Z", Dye.Own),
    )
    Shape.Leaf -> listOf(
        Piece("M0 -12C9 -7 9 5 0 11C-9 5 -9 -7 0 -12Z", Dye.Own),
        Piece("M0 -7L0 16M0 0L4 -3M0 0L-4 -3M0 6L4 3M0 6L-4 3", Dye.Paper, stroke = 1.2f),
    )
    Shape.Heart -> listOf(
        Piece("M0 8C-11 0 -9 -8 -4 -8C-1.5 -8 0 -6 0 -4.5C0 -6 1.5 -8 4 -8C9 -8 11 0 0 8Z", Dye.Own),
    )
    Shape.Bat -> listOf(
        Piece("M0 5C-2 1 -5 1 -7 4C-9 0 -13 -1 -18 1C-16 -5 -10 -9 -5 -6L-3 -9L-1.5 -6.5L1.5 -6.5L3 -9L5 -6C10 -9 16 -5 18 1C13 -1 9 0 7 4C5 1 2 1 0 5Z", Dye.Own),
    )
}

fun drawingOf(scene: Scene): Drawing = when (scene) {
    Scene.Winter -> Drawing(
        falls = Falls(listOf(Shape.Dot, Shape.Dot, Shape.Dot, Shape.Dot, Shape.Flake), count = 46, size = mapOf(Shape.Dot to Reach(1.5f, 4.5f), Shape.Flake to Reach(0.7f, 1.4f)), speed = Reach(12f, 34f), wind = Reach(-5f, 7f), swayX = 9f, swayY = 0f, spin = 24f, tilt = 60f),
        drift = listOf(
            Piece("M0 64V32C60 6 110 38 170 26S300 2 390 32V64Z", Dye.Flake0),
            Piece("M0 64V48C80 28 150 54 230 42S340 34 390 48V64Z", Dye.Flake1),
        ),
    )
    Scene.Spring -> Drawing(
        falls = Falls(listOf(Shape.Petal), count = 26, size = mapOf(Shape.Petal to Reach(0.6f, 1.2f)), speed = Reach(14f, 30f), wind = Reach(-14f, -4f), swayX = 16f, swayY = 0f, spin = 50f, tilt = 360f),
        corner = listOf(
            Piece("M94.16 7.04C57.2 14.08 32.56 29.92 6.16 28.16M48.4 19.36C41.36 33.44 39.6 40.48 29.04 47.52", Dye.Wood, stroke = 3.52f),
            Piece("M-5.52 21.66C-1.55 18.16 5.34 20.09 7.66 26.99C1.2 30.34 -5.1 26.95 -5.52 21.66ZM7.08 13.79C11.64 16.49 11.94 23.63 6.09 27.98C0.9 22.86 2.19 15.82 7.08 13.79ZM18.46 23.34C17.31 28.51 10.6 31 4.67 26.78C7.93 20.27 15.02 19.32 18.46 23.34ZM12.9 37.12C7.62 37.62 3.18 32.01 5.36 25.06C12.56 26.15 15.66 32.6 12.9 37.12ZM-1.92 36.08C-4.03 31.22 -0.07 25.27 7.22 25.19C8.41 32.38 3.23 37.31 -1.92 36.08Z", Dye.Strong0),
            Piece("M5.31 28.6A2.37 2.37 0 1 0 7.09 24.2A2.37 2.37 0 1 0 5.31 28.6Z", Dye.Sheet),
            Piece("M21.51 39.18C26.03 37.93 30.77 42.14 29.94 48.54C23.49 48.7 19.79 43.55 21.51 39.18ZM34.6 37.8C37.19 41.72 34.64 47.53 28.3 48.71C26.16 42.63 29.91 37.52 34.6 37.8ZM39.96 49.83C37.03 53.5 30.72 52.88 27.63 47.21C32.76 43.29 38.77 45.28 39.96 49.83ZM30.17 58.64C25.77 56.99 24.42 50.8 28.85 46.11C34.17 49.77 34.13 56.11 30.17 58.64ZM18.77 52.06C18.98 47.36 24.45 44.16 30.28 46.93C28.44 53.12 22.4 55.04 18.77 52.06Z", Dye.Strong0),
            Piece("M27.44 48.91A2.1 2.1 0 1 0 30.56 46.09A2.1 2.1 0 1 0 27.44 48.91Z", Dye.Sheet),
            Piece("M50.29 2.14C56.06 3.42 58.83 10.89 54.13 17.51C46.87 13.87 45.81 5.98 50.29 2.14ZM65.64 8.34C66.2 14.22 59.95 19.16 52.21 16.73C53.42 8.71 60.6 5.26 65.64 8.34ZM64.49 24.85C59.07 27.2 52.44 22.78 52.35 14.67C60.36 13.34 65.86 19.11 64.49 24.85ZM48.43 28.85C44.52 24.43 46.67 16.76 54.36 14.17C58.09 21.37 54.31 28.38 48.43 28.85ZM39.65 14.82C42.66 9.73 50.62 9.41 55.46 15.92C49.76 21.7 41.92 20.27 39.65 14.82Z", Dye.Strong0),
            Piece("M51.14 16.44A2.64 2.64 0 1 0 56.26 15.16A2.64 2.64 0 1 0 51.14 16.44Z", Dye.Sheet),
            Piece("M78.93 18.94C82.6 21.87 81.98 28.18 76.31 31.27C72.39 26.14 74.38 20.13 78.93 18.94ZM87.74 28.73C86.09 33.13 79.9 34.48 75.21 30.05C78.87 24.73 85.21 24.77 87.74 28.73ZM81.16 40.13C76.46 39.92 73.26 34.45 76.03 28.62C82.22 30.46 84.14 36.5 81.16 40.13ZM68.28 37.39C67.03 32.87 71.24 28.13 77.64 28.96C77.8 35.41 72.65 39.11 68.28 37.39ZM66.9 24.3C70.82 21.71 76.63 24.26 77.81 30.6C71.73 32.74 66.62 28.99 66.9 24.3Z", Dye.Strong0),
            Piece("M74.55 29.46A2.1 2.1 0 1 0 78.65 30.34A2.1 2.1 0 1 0 74.55 29.46Z", Dye.Sheet),
        ),
    )
    Scene.Summer -> Drawing(
        falls = Falls(listOf(Shape.Dot), count = 14, size = mapOf(Shape.Dot to Reach(1.5f, 4f)), speed = Reach(-9f, -3f), wind = Reach(-3f, 3f), swayX = 6f, swayY = 0f, spin = 0f, tilt = 0f),
        waves = listOf(Wave(26f, Dye.Flake1, phase = 30f, speed = 5f)),
        corner = listOf(
            Piece("M45.7 30A16.3 16.3 0 1 0 78.3 30A16.3 16.3 0 1 0 45.7 30Z", Dye.Strong1),
            Piece("M62 7.5L62 1.5M73.25 10.51L76.25 5.32M81.49 18.75L86.68 15.75M84.5 30L90.5 30M81.49 41.25L86.68 44.25M73.25 49.49L76.25 54.68M62 52.5L62 58.5M50.75 49.49L47.75 54.68M42.51 41.25L37.32 44.25M39.5 30L33.5 30M42.51 18.75L37.32 15.75M50.75 10.51L47.75 5.32", Dye.Strong1, stroke = 2.7f, move = Moves.Spin, x = 62f, y = 30f, phase = 0f),
        ),
        ground = Ground(
            waves = listOf(Wave(12f, Dye.Strong3, phase = 30f, speed = 7f), Wave(28f, Dye.Strong2, phase = 8f, speed = 10f), Wave(44f, Dye.Strong3, phase = 30f, speed = 6f)),
        ),
    )
    Scene.Autumn -> Drawing(
        falls = Falls(listOf(Shape.Leaf), count = 17, size = mapOf(Shape.Leaf to Reach(0.6f, 1.1f)), speed = Reach(16f, 32f), wind = Reach(-10f, 6f), swayX = 22f, swayY = 0f, spin = 40f, tilt = 360f),
        ground = Ground(
            left = Art(118f, listOf(
                Piece("M36 46.39C25.71 46.56 19.71 36.17 24.5 26.47C35.29 27.17 41.29 37.56 36 46.39Z", Dye.Strong0),
                Piece("M33.5 42.06L22 22.14M30 36L28.04 40.6M30 36L34.96 36.6M27 30.8L25.04 35.4M27 30.8L31.96 31.4", Dye.Paper, stroke = 1.2f),
                Piece("M28.66 48.66C26.55 61.88 11.89 67.22 0.56 58.89C3.89 45.23 18.55 39.89 28.66 48.66Z", Dye.Strong0),
                Piece("M22.55 50.89L-5.55 61.11M14 54L19.44 57.55M14 54L15.89 47.78M6.67 56.67L12.11 60.22M6.67 56.67L8.56 50.45", Dye.Paper, stroke = 1.56f),
                Piece("M55.53 59.93C46.2 68.02 32.67 63.1 29.6 50.49C40.06 42.8 53.59 47.72 55.53 59.93Z", Dye.Strong1),
                Piece("M49.89 57.87L23.96 48.43M42 55L43.74 60.74M42 55L47.02 51.72M35.23 52.54L36.98 58.28M35.23 52.54L40.26 49.26", Dye.Paper, stroke = 1.44f),
                Piece("M82.39 51C82.56 61.29 72.17 67.29 62.47 62.5C63.17 51.71 73.56 45.71 82.39 51Z", Dye.Strong2),
                Piece("M78.06 53.5L58.14 65M72 57L76.6 58.96M72 57L72.6 52.04M66.8 60L71.4 61.96M66.8 60L67.4 55.04", Dye.Paper, stroke = 1.2f),
                Piece("M117.18 59.5C109.4 69.09 95.22 66.59 90 54.71C98.97 45.32 113.15 47.82 117.18 59.5Z", Dye.Strong0),
                Piece("M111.27 58.46L84.09 53.67M103 57L105.71 62.35M103 57L107.38 52.9M95.91 55.75L98.62 61.1M95.91 55.75L100.29 51.65", Dye.Paper, stroke = 1.44f),
            )),
            right = Art(118f, listOf(
                Piece("M66 25.61C71.29 34.44 65.29 44.83 54.5 45.53C49.71 35.83 55.71 25.44 66 25.61Z", Dye.Strong2),
                Piece("M63.5 29.94L52 49.86M60 36L64.96 35.4M60 36L58.04 31.4M57 41.2L61.96 40.6M57 41.2L55.04 36.6", Dye.Paper, stroke = 1.2f),
                Piece("M31 54.71C27.3 65.41 14.3 67.7 6.08 59.1C10.86 48.21 23.86 45.91 31 54.71Z", Dye.Strong1),
                Piece("M25.58 55.66L0.67 60.06M18 57L22.01 60.76M18 57L20.49 52.09M11.5 58.15L15.51 61.91M11.5 58.15L13.99 53.24", Dye.Paper, stroke = 1.32f),
                Piece("M61.51 62.8C50.03 69.68 36.52 61.88 35.62 47.85C48.22 41.62 61.73 49.42 61.51 62.8Z", Dye.Strong2),
                Piece("M55.88 59.55L29.99 44.6M48 55L48.78 61.45M48 55L53.98 52.45M41.25 51.1L42.02 57.55M41.25 51.1L47.22 48.55", Dye.Paper, stroke = 1.56f),
                Piece("M90.47 46.8C90.67 59.15 78.2 66.35 66.57 60.6C67.4 47.65 79.87 40.45 90.47 46.8Z", Dye.Strong0),
                Piece("M85.27 49.8L61.37 63.6M78 54L83.52 56.36M78 54L78.72 48.04M71.76 57.6L77.28 59.96M71.76 57.6L72.48 51.64", Dye.Paper, stroke = 1.44f),
                Piece("M120.54 54.92C111.46 66.11 94.92 63.19 88.83 49.33C99.29 38.38 115.84 41.29 120.54 54.92Z", Dye.Strong1),
                Piece("M113.65 53.7L81.94 48.11M104 52L107.16 58.24M104 52L109.11 47.21M95.73 50.54L98.89 56.79M95.73 50.54L100.84 45.76", Dye.Paper, stroke = 1.68f),
            )),
        ),
    )
    Scene.Love -> Drawing(
        falls = Falls(listOf(Shape.Heart), count = 13, size = mapOf(Shape.Heart to Reach(0.8f, 1.6f)), speed = Reach(-20f, -8f), wind = Reach(-3f, 3f), swayX = 12f, swayY = 0f, spin = 8f, tilt = 20f),
        corner = listOf(
            Piece("M63.17 37.3C47.71 20.11 53.86 7.52 62.18 9.28C66.33 10.17 68.12 14.02 67.59 16.52C68.12 14.02 71.32 11.23 75.48 12.11C83.79 13.88 84.29 27.89 63.17 37.3Z", Dye.Strong0, move = Moves.Beat, x = 66f, y = 24f, phase = 0f),
            Piece("M35.94 51.76C23.33 46.66 23.33 38.41 28.18 37.21C30.61 36.6 32.55 38.18 32.91 39.63C32.55 38.18 33.52 35.87 35.95 35.27C40.8 34.06 44.67 41.34 35.94 51.76Z", Dye.Strong0, alpha = 0.6f, move = Moves.Beat, x = 34f, y = 44f, phase = 0.4f),
        ),
    )
    Scene.Halloween -> Drawing(
        falls = Falls(listOf(Shape.Bat), count = 9, size = mapOf(Shape.Bat to Reach(0.8f, 1.3f)), speed = Reach(-3f, 3f), wind = Reach(16f, 36f), swayX = 0f, swayY = 14f, spin = 0f, tilt = 15f),
        corner = listOf(
            Piece("M35.13 24.4C31.67 19.73 27.82 20.41 25.94 24.7C22.48 20.03 17.13 19.65 11.18 23.34C12.39 15.21 19.17 8.74 26.24 11.45L28.13 7.15L30.61 10.02L34.45 9.34L35.81 5.8L39.05 9.19C44.77 4.22 53.36 7.99 57.27 15.22C50.42 13.79 45.52 15.97 43.86 21.54C40.63 18.15 36.79 18.83 35.13 24.4Z", Dye.Strong3, move = Moves.Sway, x = 34f, y = 0f, phase = 0f),
            Piece("M73.06 48.4C72.05 44.51 69.41 43.94 67.09 46.21C66.08 42.32 62.74 40.69 57.97 41.51C60.85 36.6 66.88 34.21 70.72 37.78L73.04 35.52L73.9 38L76.54 38.56L78.33 36.64L79.52 39.65C84.49 37.95 89.02 42.59 89.66 48.25C85.63 45.55 81.92 45.68 79.41 48.83C78.21 45.82 75.57 45.25 73.06 48.4Z", Dye.Strong3, move = Moves.Sway, x = 74f, y = 20f, phase = 0.5f),
        ),
        ground = Ground(
            left = Art(118f, listOf(
                Piece("M46.3 25.45Q45.15 19.7 50.9 17.4", Dye.Strong2, stroke = 4.6f),
                Piece("M16.4 45A13.8 18.4 0 1 0 44 45A13.8 18.4 0 1 0 16.4 45ZM44 45A13.8 18.4 0 1 0 71.6 45A13.8 18.4 0 1 0 44 45Z", Dye.Strong0),
                Piece("M30.2 45A13.8 19.55 0 1 0 57.8 45A13.8 19.55 0 1 0 30.2 45Z", Dye.Strong1),
                Piece("M89.5 38.25Q88.75 34.5 92.5 33", Dye.Strong2, stroke = 3f),
                Piece("M70 51A9 12 0 1 0 88 51A9 12 0 1 0 70 51ZM88 51A9 12 0 1 0 106 51A9 12 0 1 0 88 51Z", Dye.Strong0),
                Piece("M79 51A9 12.75 0 1 0 97 51A9 12.75 0 1 0 79 51Z", Dye.Strong1),
            )),
            right = Art(72f, listOf(
                Piece("M36.1 29.15Q35.05 23.9 40.3 21.8", Dye.Strong2, stroke = 4.2f),
                Piece("M8.8 47A12.6 16.8 0 1 0 34 47A12.6 16.8 0 1 0 8.8 47ZM34 47A12.6 16.8 0 1 0 59.2 47A12.6 16.8 0 1 0 34 47Z", Dye.Strong0),
                Piece("M21.4 47A12.6 17.85 0 1 0 46.6 47A12.6 17.85 0 1 0 21.4 47Z", Dye.Strong1),
            )),
        ),
    )
    Scene.Candles -> Drawing(
        falls = Falls(listOf(Shape.Dot), count = 16, size = mapOf(Shape.Dot to Reach(1.2f, 3.2f)), speed = Reach(-14f, -5f), wind = Reach(-3f, 3f), swayX = 7f, swayY = 0f, spin = 0f, tilt = 0f),
        corner = listOf(
            Piece("M60 0L60 12.8", Dye.Wood, stroke = 1.2f, move = Moves.Sway, x = 60f, y = 0f, phase = 0f),
            Piece("M26.4 36.8A33.6 33.6 0 1 0 93.6 36.8A33.6 33.6 0 1 0 26.4 36.8Z", Dye.Flame, alpha = 0.55f, fades = true, move = Moves.Flicker, x = 60f, y = 36.8f, phase = 0f),
            Piece("M48.8 19.2L53.6 12.8L66.4 12.8L71.2 19.2L71.2 51.2L66.4 57.6L53.6 57.6L48.8 51.2Z", Dye.Strong0, move = Moves.Sway, x = 60f, y = 0f, phase = 0f),
            Piece("M56.8 22.4L63.2 22.4A3.2 3.2 0 0 1 66.4 25.6L66.4 44.8A3.2 3.2 0 0 1 63.2 48L56.8 48A3.2 3.2 0 0 1 53.6 44.8L53.6 25.6A3.2 3.2 0 0 1 56.8 22.4Z", Dye.Flame, move = Moves.Sway, x = 60f, y = 0f, phase = 0f),
        ),
        ground = Ground(
            left = Art(150f, listOf(
                Piece("M24 30L36 30L36 64L24 64Z", Dye.Strong0),
                Piece("M56 40L68 40L68 64L56 64Z", Dye.Strong1),
                Piece("M88 26L100 26L100 64L88 64Z", Dye.Strong3),
                Piece("M120 36L132 36L132 64L120 64Z", Dye.Strong0),
                Piece("M14 22A16 16 0 1 0 46 22A16 16 0 1 0 14 22Z", Dye.Flame, alpha = 0.6f, fades = true, move = Moves.Flicker, x = 30f, y = 27f, phase = 0f),
                Piece("M30 10C36 19 35 27 30 27S24 19 30 10Z", Dye.Flame, move = Moves.Flicker, x = 30f, y = 27f, phase = 0f),
                Piece("M46 32A16 16 0 1 0 78 32A16 16 0 1 0 46 32Z", Dye.Flame, alpha = 0.6f, fades = true, move = Moves.Flicker, x = 62f, y = 37f, phase = 0.3f),
                Piece("M62 20C68 29 67 37 62 37S56 29 62 20Z", Dye.Flame, move = Moves.Flicker, x = 62f, y = 37f, phase = 0.3f),
                Piece("M78 18A16 16 0 1 0 110 18A16 16 0 1 0 78 18Z", Dye.Flame, alpha = 0.6f, fades = true, move = Moves.Flicker, x = 94f, y = 23f, phase = 0.6f),
                Piece("M94 6C100 15 99 23 94 23S88 15 94 6Z", Dye.Flame, move = Moves.Flicker, x = 94f, y = 23f, phase = 0.6f),
                Piece("M110 28A16 16 0 1 0 142 28A16 16 0 1 0 110 28Z", Dye.Flame, alpha = 0.6f, fades = true, move = Moves.Flicker, x = 126f, y = 33f, phase = 0.85f),
                Piece("M126 16C132 25 131 33 126 33S120 25 126 16Z", Dye.Flame, move = Moves.Flicker, x = 126f, y = 33f, phase = 0.85f),
            )),
            right = Art(182f, listOf(
                Piece("M16 34L28 34L28 64L16 64Z", Dye.Strong1),
                Piece("M48 24L60 24L60 64L48 64Z", Dye.Strong3),
                Piece("M80 38L92 38L92 64L80 64Z", Dye.Strong0),
                Piece("M112 28L124 28L124 64L112 64Z", Dye.Strong1),
                Piece("M144 40L156 40L156 64L144 64Z", Dye.Strong3),
                Piece("M6 26A16 16 0 1 0 38 26A16 16 0 1 0 6 26Z", Dye.Flame, alpha = 0.6f, fades = true, move = Moves.Flicker, x = 22f, y = 31f, phase = 0.2f),
                Piece("M22 14C28 23 27 31 22 31S16 23 22 14Z", Dye.Flame, move = Moves.Flicker, x = 22f, y = 31f, phase = 0.2f),
                Piece("M38 16A16 16 0 1 0 70 16A16 16 0 1 0 38 16Z", Dye.Flame, alpha = 0.6f, fades = true, move = Moves.Flicker, x = 54f, y = 21f, phase = 0.5f),
                Piece("M54 4C60 13 59 21 54 21S48 13 54 4Z", Dye.Flame, move = Moves.Flicker, x = 54f, y = 21f, phase = 0.5f),
                Piece("M70 30A16 16 0 1 0 102 30A16 16 0 1 0 70 30Z", Dye.Flame, alpha = 0.6f, fades = true, move = Moves.Flicker, x = 86f, y = 35f, phase = 0.75f),
                Piece("M86 18C92 27 91 35 86 35S80 27 86 18Z", Dye.Flame, move = Moves.Flicker, x = 86f, y = 35f, phase = 0.75f),
                Piece("M102 20A16 16 0 1 0 134 20A16 16 0 1 0 102 20Z", Dye.Flame, alpha = 0.6f, fades = true, move = Moves.Flicker, x = 118f, y = 25f, phase = 0.1f),
                Piece("M118 8C124 17 123 25 118 25S112 17 118 8Z", Dye.Flame, move = Moves.Flicker, x = 118f, y = 25f, phase = 0.1f),
                Piece("M134 32A16 16 0 1 0 166 32A16 16 0 1 0 134 32Z", Dye.Flame, alpha = 0.6f, fades = true, move = Moves.Flicker, x = 150f, y = 37f, phase = 0.4f),
                Piece("M150 20C156 29 155 37 150 37S144 29 150 20Z", Dye.Flame, move = Moves.Flicker, x = 150f, y = 37f, phase = 0.4f),
            )),
        ),
    )
    Scene.Christmas -> Drawing(
        falls = Falls(listOf(Shape.Dot, Shape.Dot, Shape.Dot, Shape.Dot, Shape.Flake), count = 34, size = mapOf(Shape.Dot to Reach(1.5f, 4.5f), Shape.Flake to Reach(0.7f, 1.4f)), speed = Reach(12f, 34f), wind = Reach(-5f, 7f), swayX = 9f, swayY = 0f, spin = 24f, tilt = 60f),
        drift = listOf(
            Piece("M0 64V42C70 24 140 52 210 38S330 28 390 46V64Z", Dye.Flake0),
        ),
        edge = Art(260f, listOf(
            Piece("M0 1Q32.5 19 65 1Q97.5 19 130 1Q162.5 19 195 1Q227.5 19 260 1", Dye.Wood, stroke = 1.5f),
            Piece("M1.8 14A9 9 0 1 0 19.8 14A9 9 0 1 0 1.8 14Z", Dye.Strong0, alpha = 0.25f, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0f),
            Piece("M6.8 14A4 5.5 0 1 0 14.8 14A4 5.5 0 1 0 6.8 14Z", Dye.Strong0, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0f),
            Piece("M23.5 18A9 9 0 1 0 41.5 18A9 9 0 1 0 23.5 18Z", Dye.Strong1, alpha = 0.25f, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.25f),
            Piece("M28.5 18A4 5.5 0 1 0 36.5 18A4 5.5 0 1 0 28.5 18Z", Dye.Strong1, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.25f),
            Piece("M45.2 14A9 9 0 1 0 63.2 14A9 9 0 1 0 45.2 14Z", Dye.Strong2, alpha = 0.25f, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.5f),
            Piece("M50.2 14A4 5.5 0 1 0 58.2 14A4 5.5 0 1 0 50.2 14Z", Dye.Strong2, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.5f),
            Piece("M66.8 14A9 9 0 1 0 84.8 14A9 9 0 1 0 66.8 14Z", Dye.Strong3, alpha = 0.25f, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.75f),
            Piece("M71.8 14A4 5.5 0 1 0 79.8 14A4 5.5 0 1 0 71.8 14Z", Dye.Strong3, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.75f),
            Piece("M88.5 18A9 9 0 1 0 106.5 18A9 9 0 1 0 88.5 18Z", Dye.Strong0, alpha = 0.25f, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0f),
            Piece("M93.5 18A4 5.5 0 1 0 101.5 18A4 5.5 0 1 0 93.5 18Z", Dye.Strong0, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0f),
            Piece("M110.2 14A9 9 0 1 0 128.2 14A9 9 0 1 0 110.2 14Z", Dye.Strong1, alpha = 0.25f, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.25f),
            Piece("M115.2 14A4 5.5 0 1 0 123.2 14A4 5.5 0 1 0 115.2 14Z", Dye.Strong1, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.25f),
            Piece("M131.8 14A9 9 0 1 0 149.8 14A9 9 0 1 0 131.8 14Z", Dye.Strong2, alpha = 0.25f, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.5f),
            Piece("M136.8 14A4 5.5 0 1 0 144.8 14A4 5.5 0 1 0 136.8 14Z", Dye.Strong2, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.5f),
            Piece("M153.5 18A9 9 0 1 0 171.5 18A9 9 0 1 0 153.5 18Z", Dye.Strong3, alpha = 0.25f, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.75f),
            Piece("M158.5 18A4 5.5 0 1 0 166.5 18A4 5.5 0 1 0 158.5 18Z", Dye.Strong3, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.75f),
            Piece("M175.2 14A9 9 0 1 0 193.2 14A9 9 0 1 0 175.2 14Z", Dye.Strong0, alpha = 0.25f, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0f),
            Piece("M180.2 14A4 5.5 0 1 0 188.2 14A4 5.5 0 1 0 180.2 14Z", Dye.Strong0, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0f),
            Piece("M196.8 14A9 9 0 1 0 214.8 14A9 9 0 1 0 196.8 14Z", Dye.Strong1, alpha = 0.25f, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.25f),
            Piece("M201.8 14A4 5.5 0 1 0 209.8 14A4 5.5 0 1 0 201.8 14Z", Dye.Strong1, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.25f),
            Piece("M218.5 18A9 9 0 1 0 236.5 18A9 9 0 1 0 218.5 18Z", Dye.Strong2, alpha = 0.25f, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.5f),
            Piece("M223.5 18A4 5.5 0 1 0 231.5 18A4 5.5 0 1 0 223.5 18Z", Dye.Strong2, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.5f),
            Piece("M240.2 14A9 9 0 1 0 258.2 14A9 9 0 1 0 240.2 14Z", Dye.Strong3, alpha = 0.25f, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.75f),
            Piece("M245.2 14A4 5.5 0 1 0 253.2 14A4 5.5 0 1 0 245.2 14Z", Dye.Strong3, move = Moves.Twinkle, x = 0f, y = 0f, phase = 0.75f),
        )),
    )
    Scene.Fireworks -> Drawing(
        falls = Falls(listOf(Shape.Dot), count = 26, size = mapOf(Shape.Dot to Reach(1.5f, 4f)), speed = Reach(10f, 24f), wind = Reach(-4f, 5f), swayX = 8f, swayY = 0f, spin = 0f, tilt = 0f),
        corner = listOf(
            Piece("M62 20.64L62 8.4M66.06 21.57L71.37 10.54M69.32 24.16L78.89 16.53M71.13 27.92L83.06 25.19M71.13 32.08L83.06 34.81M69.32 35.84L78.89 43.47M66.06 38.43L71.37 49.46M62 39.36L62 51.6M57.94 38.43L52.63 49.46M54.68 35.84L45.11 43.47M52.87 32.08L40.94 34.81M52.87 27.92L40.94 25.19M54.68 24.16L45.11 16.53M57.94 21.57L52.63 10.54", Dye.Strong0, stroke = 1.8f, move = Moves.Burst, x = 62f, y = 30f, phase = 0f),
            Piece("M60.42 2.64A1.58 1.58 0 1 0 63.58 2.64A1.58 1.58 0 1 0 60.42 2.64ZM82.4 11.7A1.58 1.58 0 1 0 84.38 14.18A1.58 1.58 0 1 0 82.4 11.7ZM89.03 34.54A1.58 1.58 0 1 0 88.32 37.63A1.58 1.58 0 1 0 89.03 34.54ZM75.3 53.96A1.58 1.58 0 1 0 72.44 55.34A1.58 1.58 0 1 0 75.3 53.96ZM51.56 55.34A1.58 1.58 0 1 0 48.7 53.96A1.58 1.58 0 1 0 51.56 55.34ZM35.68 37.63A1.58 1.58 0 1 0 34.97 34.54A1.58 1.58 0 1 0 35.68 37.63ZM39.62 14.18A1.58 1.58 0 1 0 41.6 11.7A1.58 1.58 0 1 0 39.62 14.18Z", Dye.Strong1, move = Moves.Burst, x = 62f, y = 30f, phase = 0f),
            Piece("M72.44 5.38A1.58 1.58 0 1 0 75.61 5.38A1.58 1.58 0 1 0 72.44 5.38ZM87.76 22.81A1.58 1.58 0 1 0 89.74 25.29A1.58 1.58 0 1 0 87.76 22.81ZM83.68 45.66A1.58 1.58 0 1 0 82.98 48.75A1.58 1.58 0 1 0 83.68 45.66ZM63.28 56.72A1.58 1.58 0 1 0 60.42 58.09A1.58 1.58 0 1 0 63.28 56.72ZM41.91 47.66A1.58 1.58 0 1 0 39.06 46.28A1.58 1.58 0 1 0 41.91 47.66ZM35.67 25.3A1.58 1.58 0 1 0 34.97 22.21A1.58 1.58 0 1 0 35.67 25.3ZM49.26 6.48A1.58 1.58 0 1 0 51.23 4.01A1.58 1.58 0 1 0 49.26 6.48Z", Dye.Strong0, move = Moves.Burst, x = 62f, y = 30f, phase = 0f),
        ),
        ground = Ground(
            left = Art(118f, listOf(
                Piece("M60 27.94L60 17.4M63.5 28.74L68.07 19.24M66.3 30.97L74.54 24.4M67.86 34.21L78.13 31.86M67.86 37.79L78.13 40.14M66.3 41.03L74.54 47.6M63.5 43.26L68.07 52.76M60 44.06L60 54.6M56.5 43.26L51.93 52.76M53.7 41.03L45.46 47.6M52.14 37.79L41.87 40.14M52.14 34.21L41.87 31.86M53.7 30.97L45.46 24.4M56.5 28.74L51.93 19.24", Dye.Strong2, stroke = 1.55f, move = Moves.Burst, x = 60f, y = 36f, phase = 0.3f),
                Piece("M58.64 12.44A1.36 1.36 0 1 0 61.36 12.44A1.36 1.36 0 1 0 58.64 12.44ZM77.57 20.24A1.36 1.36 0 1 0 79.27 22.38A1.36 1.36 0 1 0 77.57 20.24ZM83.27 39.91A1.36 1.36 0 1 0 82.67 42.57A1.36 1.36 0 1 0 83.27 39.91ZM71.45 56.64A1.36 1.36 0 1 0 68.99 57.82A1.36 1.36 0 1 0 71.45 56.64ZM51.01 57.82A1.36 1.36 0 1 0 48.55 56.64A1.36 1.36 0 1 0 51.01 57.82ZM37.33 42.57A1.36 1.36 0 1 0 36.73 39.91A1.36 1.36 0 1 0 37.33 42.57ZM40.73 22.38A1.36 1.36 0 1 0 42.43 20.24A1.36 1.36 0 1 0 40.73 22.38Z", Dye.Strong3, move = Moves.Burst, x = 60f, y = 36f, phase = 0.3f),
                Piece("M68.99 14.8A1.36 1.36 0 1 0 71.72 14.8A1.36 1.36 0 1 0 68.99 14.8ZM82.18 29.81A1.36 1.36 0 1 0 83.88 31.94A1.36 1.36 0 1 0 82.18 29.81ZM78.67 49.48A1.36 1.36 0 1 0 78.06 52.14A1.36 1.36 0 1 0 78.67 49.48ZM61.1 59A1.36 1.36 0 1 0 58.64 60.19A1.36 1.36 0 1 0 61.1 59ZM42.7 51.2A1.36 1.36 0 1 0 40.24 50.02A1.36 1.36 0 1 0 42.7 51.2ZM37.33 31.95A1.36 1.36 0 1 0 36.72 29.29A1.36 1.36 0 1 0 37.33 31.95ZM49.03 15.75A1.36 1.36 0 1 0 50.73 13.62A1.36 1.36 0 1 0 49.03 15.75Z", Dye.Strong2, move = Moves.Burst, x = 60f, y = 36f, phase = 0.3f),
            )),
            middle = Art(72f, listOf(
                Piece("M36 22.38L36 9.8M40.17 23.33L45.63 12M43.52 26L53.36 18.16M45.38 29.86L57.64 27.06M45.38 34.14L57.64 36.94M43.52 38L53.36 45.84M40.17 40.67L45.63 52M36 41.62L36 54.2M31.83 40.67L26.37 52M28.48 38L18.64 45.84M26.62 34.14L14.36 36.94M26.62 29.86L14.36 27.06M28.48 26L18.64 18.16M31.83 23.33L26.37 12", Dye.Strong1, stroke = 1.85f, move = Moves.Burst, x = 36f, y = 32f, phase = 0.5f),
                Piece("M34.37 3.88A1.63 1.63 0 1 0 37.63 3.88A1.63 1.63 0 1 0 34.37 3.88ZM56.97 13.19A1.63 1.63 0 1 0 59 15.74A1.63 1.63 0 1 0 56.97 13.19ZM63.78 36.67A1.63 1.63 0 1 0 63.05 39.84A1.63 1.63 0 1 0 63.78 36.67ZM49.67 56.63A1.63 1.63 0 1 0 46.73 58.04A1.63 1.63 0 1 0 49.67 56.63ZM25.27 58.04A1.63 1.63 0 1 0 22.33 56.63A1.63 1.63 0 1 0 25.27 58.04ZM8.95 39.84A1.63 1.63 0 1 0 8.22 36.67A1.63 1.63 0 1 0 8.95 39.84ZM13 15.74A1.63 1.63 0 1 0 15.03 13.19A1.63 1.63 0 1 0 13 15.74Z", Dye.Strong2, move = Moves.Burst, x = 36f, y = 32f, phase = 0.5f),
                Piece("M46.73 6.69A1.63 1.63 0 1 0 49.99 6.69A1.63 1.63 0 1 0 46.73 6.69ZM62.48 24.61A1.63 1.63 0 1 0 64.51 27.16A1.63 1.63 0 1 0 62.48 24.61ZM58.29 48.09A1.63 1.63 0 1 0 57.56 51.27A1.63 1.63 0 1 0 58.29 48.09ZM37.31 59.46A1.63 1.63 0 1 0 34.38 60.87A1.63 1.63 0 1 0 37.31 59.46ZM15.35 50.15A1.63 1.63 0 1 0 12.42 48.73A1.63 1.63 0 1 0 15.35 50.15ZM8.94 27.17A1.63 1.63 0 1 0 8.21 24A1.63 1.63 0 1 0 8.94 27.17ZM22.9 7.83A1.63 1.63 0 1 0 24.93 5.29A1.63 1.63 0 1 0 22.9 7.83Z", Dye.Strong1, move = Moves.Burst, x = 36f, y = 32f, phase = 0.5f),
            )),
            right = Art(118f, listOf(
                Piece("M58 27.42L58 16.2M61.72 28.27L66.59 18.16M64.71 30.65L73.48 23.65M66.36 34.09L77.3 31.59M66.36 37.91L77.3 40.41M64.71 41.35L73.48 48.35M61.72 43.73L66.59 53.84M58 44.58L58 55.8M54.28 43.73L49.41 53.84M51.29 41.35L42.52 48.35M49.64 37.91L38.7 40.41M49.64 34.09L38.7 31.59M51.29 30.65L42.52 23.65M54.28 28.27L49.41 18.16", Dye.Strong3, stroke = 1.65f, move = Moves.Burst, x = 58f, y = 36f, phase = 0.7f),
                Piece("M56.55 10.92A1.45 1.45 0 1 0 59.45 10.92A1.45 1.45 0 1 0 56.55 10.92ZM76.7 19.23A1.45 1.45 0 1 0 78.51 21.5A1.45 1.45 0 1 0 76.7 19.23ZM82.77 40.17A1.45 1.45 0 1 0 82.13 43A1.45 1.45 0 1 0 82.77 40.17ZM70.19 57.97A1.45 1.45 0 1 0 67.57 59.23A1.45 1.45 0 1 0 70.19 57.97ZM48.43 59.23A1.45 1.45 0 1 0 45.81 57.97A1.45 1.45 0 1 0 48.43 59.23ZM33.87 43A1.45 1.45 0 1 0 33.23 40.17A1.45 1.45 0 1 0 33.87 43ZM37.49 21.5A1.45 1.45 0 1 0 39.3 19.23A1.45 1.45 0 1 0 37.49 21.5Z", Dye.Strong0, move = Moves.Burst, x = 58f, y = 36f, phase = 0.7f),
                Piece("M67.57 13.43A1.45 1.45 0 1 0 70.47 13.43A1.45 1.45 0 1 0 67.57 13.43ZM81.61 29.41A1.45 1.45 0 1 0 83.42 31.68A1.45 1.45 0 1 0 81.61 29.41ZM77.88 50.35A1.45 1.45 0 1 0 77.23 53.18A1.45 1.45 0 1 0 77.88 50.35ZM59.17 60.49A1.45 1.45 0 1 0 56.55 61.75A1.45 1.45 0 1 0 59.17 60.49ZM39.58 52.18A1.45 1.45 0 1 0 36.97 50.92A1.45 1.45 0 1 0 39.58 52.18ZM33.86 31.69A1.45 1.45 0 1 0 33.22 28.86A1.45 1.45 0 1 0 33.86 31.69ZM46.32 14.44A1.45 1.45 0 1 0 48.13 12.17A1.45 1.45 0 1 0 46.32 14.44Z", Dye.Strong3, move = Moves.Burst, x = 58f, y = 36f, phase = 0.7f),
            )),
        ),
    )
}
