package us.areaz.elliptical.workouts

/** A stretch of a workout, from [at] seconds into its video. [pace] is a hint for the rider; only they can pedal faster. */
class Part(val at: Int, val name: String, val level: Int, val ramp: Int, val pace: String, val fast: Boolean = false)

/** A video we have picked, with what the machine should do along with it. [end] is where the riding stops; stretches may follow. */
class Workout(val id: String, val video: String, val title: String, val by: String, val minutes: Int, val grade: String, val parts: List<Part>, val end: Int) {
    val easy = parts.minOf { it.level }
    fun until(i: Int) = if (i + 1 < parts.size) parts[i + 1].at else end

    companion object {
        /** Steeper with more resistance, but never by much. */
        private fun ramp(level: Int) = when { level <= 3 -> 1; level <= 5 -> 2; level <= 7 -> 3; level <= 10 -> 4; else -> 5 }

        /** Reads a plan like "0 e Get ready;200 r6 Add resistance;694 f3": seconds in, what to do, and what to call it.
         * e is easy, r a steady stretch at that level, f a fast one. Words after a bar replace the hint. */
        fun read(plan: String) = plan.split(';').map { part ->
            val (at, kind, name) = (part.substringBefore('|') + "  ").split(' ', limit = 3)
            val level = if (kind == "e") 3 else kind.drop(1).toInt()
            val fast = kind[0] == 'f'
            Part(at.toInt(), name.trim().ifEmpty { if (kind == "e") "Easy" else if (fast) "Push the pace" else "Level $level" }, level, ramp(level),
                part.substringAfter('|', if (kind == "e") "An easy pace" else if (fast) "Go for 75 rpm or more" else "Aim for 55 to 65 rpm"), fast)
        }

        private const val SUNNY = "Sunny Health & Fitness"

        /** The times are the trainers' own. Their levels are for other machines, so ours only follow the shape. The ramp is ours. */
        val ALL = listOf(
            Workout("intervals-20", "d2LyH1DupIA", "20 minute intervals for beginners", SUNNY, 21, "Beginner", read(
                "0 e Get ready;23 e Warm up;200 r6 Add resistance;321 e;377 r6 Add resistance;497 e;570 r6 Add resistance;694 f3;718 r6 Steady;752 f3;783 r6 Steady;843 f3;873 r6 Steady;" +
                "933 f3;963 r6 Steady;1020 f3;1058 r6 Steady;1110 f6 Final push;1175 e Cool down"), 1233),
            Workout("levels-10", "t9KVWTROVb0", "Pyramid levels", SUNNY, 11, "Beginner", read(
                "0 e Get ready;20 e Warm up;80 r4;110 r5;140 r6;170 r7;200 r8;230 r9;260 r10 Top level;295 r9;323 r8;353 r7;381 r6;411 r5;441 r4;490 f10 Burst;530 r4;555 f10 Last burst;592 e Cool down"), 645),
            Workout("climb-10", "LlunLUMupv4", "Step by step climb", SUNNY, 11, "Beginner", read(
                "0 e Get ready;45 r4;96 r6;152 r8;215 e Recover;393 r4;460 r7;513 r8;575 r9;618 r10 Top level"), 667),
            Workout("this-or-that-10", "VrJIsDquoEA", "This or that?", SUNNY, 12, "Beginner", read(
                "0 e Get ready;36 e Warm up;105 r4;157 r4;211 r5;279 r5;338 r6;399 r6;456 r7;512 r7;573 r8;637 r8;695 e Cool down"), 722),
            Workout("jog-sprint-15", "JuIVGB2IBL0", "Jog and sprint, with a how-to", SUNNY, 15, "Beginner", read(
                "0 e How to use it;190 e Warm up;277 r4 Jog;321 f4 Sprint;337 r5 Jog;376 f5 Sprint;399 r6 Jog;444 f6 Sprint;465 r7 Jog;500 f7 Sprint;519 r8 Jog;556 f8 Sprint;578 r7 Jog;617 f7 Sprint;" +
                "636 r6 Jog;678 f6 Sprint;697 r5 Jog;739 f5 Sprint;757 r4 Jog;799 f4 Sprint;817 e Cool down"), 900),
            Workout("easy-20", "EDwrcKHAR7w", "Easy 20 minutes", SUNNY, 20, "Beginner", read(
                "0 e Get ready;17 e Warm up;320 r5 Easy climb;617 r4 Light push|A little quicker;917 r5 Climb and push|A little quicker;1098 e Cool down"), 1229),
            Workout("stamina-20", "xpfJKIvDZMg", "Stamina and strength", SUNNY, 21, "Beginner", read(
                "0 e Get ready;40 e Warm up;221 f3;247 e;308 f3;336 e;397 f3;427 e;488 f3;518 e;577 f3;607 e;666 r6 Add resistance;697 e;757 r6 Add resistance;786 e;846 r6 Add resistance;877 e;" +
                "933 r6 Add resistance;966 e;1026 r6 Add resistance;1056 e;1110 r6 Add resistance;1145 e Cool down"), 1250),
            Workout("pyramid-20", "Nbj9boIcgT0", "20 minute pyramid", SUNNY, 20, "Medium", read(
                "0 e Get ready;23 e Warm up;194 f4 60 seconds;252 e;312 f4 50 seconds;362 e;412 f4 40 seconds;452 e;494 f4 30 seconds;520 e;549 f4 20 seconds;570 e;591 f4 10 seconds;601 e;611 f4 20 seconds;632 e;" +
                "651 f4 30 seconds;681 e;712 f4 40 seconds;752 e;791 f4 50 seconds;839 e;893 f4 60 seconds;950 e;1012 f5 Finisher|20 s fast, 10 s easy;1151 e Cool down"), 1228),
            Workout("ultimate-20", "GvhrnvOGShw", "Ultimate 20 minutes", SUNNY, 20, "Medium", read(
                "0 e Warm up;78 r5 Warm up;153 r6 Moderate;272 f8 Sprint;390 e Recover;455 r7 Moderate;575 r11 Heavy;691 e Recover;752 r8 Strong|Push hard;872 f10 All out;990 e Cool down"), 1177),
            Workout("quarters-20", "l3rfhVUBuB0", "Resistance pyramid", SUNNY, 21, "Medium", read(
                "0 e Warm up;204 r5;264 r8;323 r11;380 r13 Top level;441 r11;500 r8;560 r5;625 e Recover;684 r5;742 r8;802 r11;861 r13 Top level;922 r11;985 r8;1042 f5 Final sprint;1098 e Cool down"), 1200),
            Workout("elixir-30", "nJ4kJvSF9dE", "30 minute calorie burner", SUNNY, 28, "Medium", read(
                "0 e Get ready;65 e Easy jog;166 r4 Relaxed;240 f4 Fast;269 r4 Relaxed;329 f4 Fast;361 r4 Relaxed;418 f4 Fast;449 r4 Relaxed;509 f4 Fast;539 r4 Relaxed;599 f4 Fast;632 f7 Fast and hard;689 r4 Relaxed;750 f4 Fast;" +
                "811 f7 Fast and hard;869 r4 Relaxed;928 f4 Fast;990 f7 Fast and hard;1048 r4 Relaxed;1109 f4 Fast;1169 f7 Fast and hard;1199 r4 Relaxed;1227 f7 Fast and hard;1260 r4 Relaxed;1290 f7 Fast and hard;" +
                "1318 r4 Relaxed;1350 f7 Fast and hard;1379 r4 Relaxed;1410 f7 Fast and hard;1439 r4 Relaxed;1470 f7 Fast and hard;1498 e Cool down"), 1657),
            Workout("all-out-10", "F0oRyJCEzfA", "10 minutes all out", SUNNY, 11, "Hard", read(
                "0 e Get ready;24 e Warm up;88 f6 All out;117 e;147 f6 All out;178 e;208 f6 All out;238 e;268 f6 All out;298 e;330 f6 All out;359 e;387 f6 All out;420 e;449 f6 All out;477 e;509 f6 Last one;539 e Cool down"), 634),
            Workout("express-10", "uuJLHIaR5X4", "Sprint pyramid", SUNNY, 13, "Hard", read(
                "0 e Get ready;20 e Warm up;140 f5 15 seconds;153 e;184 f5 20 seconds;203 e;244 f5 30 seconds;274 e;333 f5 One minute;393 e Long rest;514 f5 30 seconds;544 e;604 f5 20 seconds;623 e;664 f5 Last 15;679 e Cool down"), 754),
            Workout("climber-15", "Lf2u8UMvI68", "15 minute cardio climb", SUNNY, 16, "Hard", read(
                "0 e Get ready;25 e Warm up;210 e Rest;284 f7 Climb 1;329 e;355 f7 Climb 2;392 e;410 f7 Climb 3;450 e;470 f7 Climb 4;510 e;530 f7 Climb 5;570 e;590 f7 Climb 6;630 e;650 f7 Climb 7;690 e;710 f7 Climb 8;750 e;" +
                "770 f7 Climb 9;810 e;830 f7 Last climb;870 e;890 e Cool down"), 980),
            Workout("descending-20", "bJsw_ecfoFQ", "Descending intervals", SUNNY, 20, "Hard", read(
                "0 e Get ready;116 r4 Warm up;180 f5 One minute;243 e;273 f5 One minute;333 e;360 f5 One minute;421 e;460 f5 One minute;523 e;566 r10 Heavy|30 s hard, 15 s easy;737 e Recover;772 f8 Finisher|20 s fast, 10 s easy;1023 e Cool down"), 1210),
            Workout("resistance-25", "Fp415zNjmbw", "High resistance climbs", SUNNY, 28, "Hard", read(
                "0 e Get ready;30 e Warm up;" + listOf(256 to listOf(0, 28, 62, 121, 209, 268, 298, 329), 718 to listOf(0, 31, 62, 122, 215, 273, 307, 334), 1185 to listOf(0, 30, 60, 120, 209, 270, 300, 330)).joinToString("") { (from, t) ->
                    listOf("r4", "r6", "r8", "r10 Top level", "r8", "r6", "r4", if (from == 1185) "e Cool down" else "e Recover").mapIndexed { i, p -> "${from + t[i]} $p" }.joinToString(";", postfix = if (from == 1185) "" else ";") }), 1651),
            Workout("heart-30", "9mhcHHUxMuQ", "30 minute heart pumper", SUNNY, 31, "Hard", read(
                "0 e Get ready;30 e Warm up;155 r4 Jog;205 f5 Sprint;236 r5 Run;265 r4 Jog;385 f5 Sprint;415 r5 Run;445 r4 Jog;566 f5 Sprint;595 r5 Run;626 r4 Jog;745 f5 Sprint;775 r5 Run;805 r4 Jog;925 f5 Sprint;955 r5 Run;" +
                "985 r4 Jog;1105 f5 Sprint;1135 r5 Run;1165 r4 Jog;1286 f5 Sprint;1315 r5 Run;1345 r4 Jog;1465 f5 Sprint;1495 r5 Run;1525 r4 Jog;1645 f5 Last sprint;1675 r5 Run;1705 r4 Jog;1748 e Cool down"), 1831),
        ).sortedBy { it.minutes }
    }
}

/** What plays during a ride. Without a [plan] the rider sets everything. */
class Film(val video: String, val title: String, val plan: Workout? = null)
