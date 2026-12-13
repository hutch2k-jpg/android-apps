package com.mike.taichifundamentals;

/** All teaching content and animation key poses. Fully offline, no assets. */
class Item {
    final String name, focus, cue, weight, breath, mistakes, tip;
    final String[] steps;
    final Pose[] poses;
    Item(String name, String focus, String cue, String weight, String[] steps,
         String breath, String mistakes, String tip, Pose[] poses) {
        this.name = name; this.focus = focus; this.cue = cue; this.weight = weight;
        this.steps = steps; this.breath = breath; this.mistakes = mistakes;
        this.tip = tip; this.poses = poses;
    }
}

class Data {
    // Joint indices (see FigureView).
    static final int HEAD=0,NECK=1,SHL=2,ELL=3,WRL=4,SHR=5,ELR=6,WRR=7,
            HIPL=8,KNEEL=9,ANKL=10,HIPR=11,KNEER=12,ANKR=13,PELVIS=14,CHEST=15;

    /** Copy a pose and override joints: mod(base, JOINT, x, y, JOINT, x, y, ...) */
    static Pose mod(Pose base, float... triples) {
        Pose p = new Pose();
        for (int i = 0; i < 16; i++) { p.j[i][0] = base.j[i][0]; p.j[i][1] = base.j[i][1]; }
        for (int i = 0; i + 2 < triples.length; i += 3) {
            int j = (int) triples[i]; p.j[j][0] = triples[i + 1]; p.j[j][1] = triples[i + 2];
        }
        return p;
    }

    /** Mirror a pose left-right (for practising the other side). */
    static Pose mirror(Pose a) {
        int[] swap = {0,1,5,6,7,2,3,4,11,12,13,8,9,10,14,15};
        Pose p = new Pose();
        for (int i = 0; i < 16; i++) { p.j[i][0] = 1f - a.j[swap[i]][0]; p.j[i][1] = a.j[swap[i]][1]; }
        return p;
    }

    // ---- Base postures -------------------------------------------------
    static final Pose WUJI = new Pose(
        .50f,.14f, .50f,.22f, .42f,.25f, .38f,.40f, .40f,.54f,
        .58f,.25f, .62f,.40f, .60f,.54f, .45f,.52f, .44f,.71f, .43f,.90f,
        .55f,.52f, .56f,.71f, .57f,.90f, .50f,.52f, .50f,.34f);
    static final Pose SINK = mod(WUJI, HEAD,.50f,.17f, NECK,.50f,.25f, SHL,.42f,.28f, SHR,.58f,.28f,
        ELL,.38f,.43f, ELR,.62f,.43f, WRL,.40f,.56f, WRR,.60f,.56f, HIPL,.45f,.55f, HIPR,.55f,.55f,
        KNEEL,.43f,.72f, KNEER,.57f,.72f, PELVIS,.50f,.55f, CHEST,.50f,.37f);
    static final Pose SWAY_L = mod(SINK, HEAD,.46f,.17f, NECK,.46f,.25f, CHEST,.46f,.37f, PELVIS,.46f,.55f,
        SHL,.38f,.28f, SHR,.54f,.28f, ELL,.34f,.43f, ELR,.58f,.43f, WRL,.36f,.56f, WRR,.56f,.56f,
        HIPL,.41f,.55f, HIPR,.51f,.55f, KNEEL,.41f,.72f, KNEER,.56f,.71f);
    static final Pose SWAY_R = mirror(SWAY_L);

    static final Pose HORSE = mod(SINK, HIPL,.44f,.56f, HIPR,.56f,.56f, KNEEL,.33f,.72f, KNEER,.67f,.72f,
        ANKL,.30f,.90f, ANKR,.70f,.90f, PELVIS,.50f,.56f,
        ELL,.30f,.42f, ELR,.70f,.42f, WRL,.37f,.50f, WRR,.63f,.50f);
    static final Pose HORSE_LOW = mod(HORSE, HEAD,.50f,.20f, NECK,.50f,.28f, CHEST,.50f,.40f, PELVIS,.50f,.59f,
        HIPL,.44f,.59f, HIPR,.56f,.59f, KNEEL,.31f,.73f, KNEER,.69f,.73f, SHL,.42f,.31f, SHR,.58f,.31f,
        ELL,.30f,.45f, ELR,.70f,.45f, WRL,.37f,.53f, WRR,.63f,.53f);

    static final Pose BOW_L = mod(SINK, PELVIS,.485f,.54f, CHEST,.485f,.36f, HEAD,.485f,.16f, NECK,.485f,.24f,
        SHL,.41f,.27f, SHR,.56f,.27f, HIPL,.44f,.54f, KNEEL,.35f,.71f, ANKL,.34f,.90f,
        HIPR,.54f,.54f, KNEER,.61f,.72f, ANKR,.67f,.90f);
    static final Pose BOW_R = mirror(BOW_L);
    static final Pose BOW_L_BACK = mod(BOW_L, PELVIS,.52f,.54f, CHEST,.52f,.36f, HEAD,.52f,.16f, NECK,.52f,.24f,
        SHL,.44f,.27f, SHR,.60f,.27f, HIPL,.47f,.54f, HIPR,.57f,.54f, KNEEL,.40f,.71f, KNEER,.60f,.71f);

    // Empty stance: weight on the right leg, left foot light (toe touching).
    static final Pose EMPTY_L = mod(SINK, PELVIS,.52f,.54f, CHEST,.52f,.36f, HEAD,.52f,.16f, NECK,.52f,.24f,
        SHL,.44f,.27f, SHR,.60f,.27f, HIPL,.47f,.54f, KNEEL,.42f,.70f, ANKL,.40f,.89f,
        HIPR,.57f,.54f, KNEER,.57f,.72f, ANKR,.58f,.90f);
    static final Pose EMPTY_R = mirror(EMPTY_L);

    static final Pose HOLD_BALL = mod(EMPTY_L, ELL,.35f,.45f, WRL,.43f,.44f, ELR,.67f,.45f, WRR,.59f,.38f);
    static final Pose HOLD_BALL_R = mirror(HOLD_BALL);

    // ---- Movement key poses -------------------------------------------
    static final Pose COMM_UP = mod(WUJI, ELL,.36f,.38f, WRL,.37f,.31f, ELR,.64f,.38f, WRR,.63f,.31f);
    static final Pose COMM_PRESS = mod(SINK, ELL,.37f,.45f, WRL,.41f,.52f, ELR,.63f,.45f, WRR,.59f,.52f);

    static final Pose PART_L = mod(BOW_L, ELL,.35f,.36f, WRL,.29f,.23f, ELR,.64f,.44f, WRR,.65f,.58f);
    static final Pose PART_R = mirror(PART_L);

    static final Pose CRANE = mod(EMPTY_L, ELR,.67f,.31f, WRR,.62f,.15f, ELL,.37f,.43f, WRL,.38f,.57f,
        KNEEL,.41f,.69f, ANKL,.39f,.88f);

    static final Pose BRUSH_L = mod(BOW_L, ELL,.37f,.50f, WRL,.36f,.65f, ELR,.65f,.43f, WRR,.64f,.29f);
    static final Pose BRUSH_R = mirror(BRUSH_L);

    static final Pose PIPA = mod(EMPTY_L, ELL,.38f,.46f, WRL,.46f,.33f, ELR,.64f,.52f, WRR,.55f,.47f,
        ANKL,.41f,.87f, KNEEL,.43f,.69f);

    static final Pose REPULSE_L = mod(BOW_L_BACK, ELL,.36f,.40f, WRL,.37f,.28f, ELR,.64f,.46f, WRR,.61f,.53f,
        ANKL,.36f,.89f);
    static final Pose REPULSE_R = mirror(REPULSE_L);

    static final Pose WARD = mod(BOW_L, ELL,.35f,.44f, WRL,.46f,.35f, ELR,.63f,.45f, WRR,.61f,.55f);
    static final Pose ROLLBACK = mod(BOW_L_BACK, ELL,.36f,.46f, WRL,.41f,.47f, ELR,.64f,.46f, WRR,.59f,.44f);
    static final Pose PRESS = mod(BOW_L, ELL,.38f,.46f, WRL,.49f,.37f, ELR,.62f,.46f, WRR,.54f,.39f);
    static final Pose PUSH = mod(BOW_L, ELL,.38f,.42f, WRL,.41f,.33f, ELR,.62f,.42f, WRR,.59f,.33f);

    static final Pose WAVE_L = mod(HORSE, HEAD,.45f,.17f, NECK,.45f,.25f, CHEST,.45f,.37f, PELVIS,.45f,.56f,
        SHL,.37f,.28f, SHR,.53f,.28f, HIPL,.40f,.56f, HIPR,.51f,.56f, KNEEL,.32f,.72f, KNEER,.63f,.71f,
        ELL,.31f,.38f, WRL,.35f,.26f, ELR,.60f,.46f, WRR,.55f,.55f);
    static final Pose WAVE_R = mirror(WAVE_L);
    static final Pose WAVE_C = mod(HORSE, ELL,.35f,.44f, WRL,.43f,.40f, ELR,.65f,.44f, WRR,.57f,.40f);

    static final Pose ROOSTER_L = mod(EMPTY_L, KNEEL,.39f,.55f, ANKL,.47f,.70f,
        ELR,.67f,.31f, WRR,.63f,.15f, ELL,.37f,.44f, WRL,.38f,.56f);
    static final Pose ROOSTER_R = mirror(ROOSTER_L);

    static final Pose CLOSE_CROSS = mod(WUJI, ELL,.37f,.45f, WRL,.54f,.41f, ELR,.63f,.45f, WRR,.46f,.41f);
    static final Pose CLOSE_DOWN = mod(SINK, ELL,.37f,.45f, WRL,.41f,.57f, ELR,.63f,.45f, WRR,.59f,.57f);

    // ---- Stances --------------------------------------------------------
    static Item[] stances() {
        return new Item[]{
            new Item("Wuji (Standing)", "Stillness, alignment and rooting",
                "Stand tall, sink down, breathe slowly.",
                "50 / 50 — even on both feet",
                new String[]{
                    "Stand with feet hip-width apart, toes pointing forward, knees soft (not locked).",
                    "Let your weight settle evenly through both feet. Imagine roots growing from the soles.",
                    "Tuck the tailbone very slightly, lengthen the spine, and let the crown of the head float up.",
                    "Shoulders drop, elbows hang heavy, hands rest lightly by your thighs, palms facing back.",
                    "Breathe slowly into the lower belly. Stay for 1–3 minutes, relaxing a little more on each exhale."},
                "Natural slow breathing. Inhale and feel tall; exhale and feel yourself sink and root.",
                "Locking the knees; lifting the shoulders toward the ears; leaning back on the heels; holding the breath.",
                "Start every practice here for a minute. If standing still is hard, that is exactly the training.",
                new Pose[]{WUJI, SINK, SWAY_L, SINK, SWAY_R}),
            new Item("Horse Stance", "Leg strength and a stable, low centre",
                "Sit down into the stance like onto a high stool.",
                "50 / 50 — even, sunk into both legs",
                new String[]{
                    "Step the feet out to about one-and-a-half shoulder widths, toes forward or turned out slightly.",
                    "Bend the knees and sit the hips down and back, as if onto a high stool behind you.",
                    "Keep knees tracking over the toes — not collapsing inward — and the torso upright.",
                    "Draw the hands into loose fists at the waist, elbows pointing back, shoulders down.",
                    "Hold, breathing steadily. Rise slowly by pressing through the feet when you finish."},
                "Steady breathing. Exhale as you sink a fraction lower; never hold your breath.",
                "Knees caving in; heels lifting; leaning the chest forward; going so low you shake and tense up.",
                "Hold 20–30 seconds at a comfortable height, rest, and repeat 3 times. Lower only as strength allows.",
                new Pose[]{WUJI, HORSE, HORSE_LOW, HORSE}),
            new Item("Bow Stance", "Forward step with a clear front/back weight split",
                "Front knee bent, back leg straight — like drawing a bow.",
                "About 70% front leg / 30% back leg",
                new String[]{
                    "Step one foot forward about a leg-length, heel down first, toes forward.",
                    "Bend the front knee until it is roughly over the front toes. Keep the front shin fairly upright.",
                    "Straighten the back leg, back foot turned out about 45 degrees, heel pressed into the floor.",
                    "Hips and chest face the direction of the front foot. Spine upright, tailbone tucked slightly.",
                    "Shift back and forth slowly to feel the weight pour between the legs without the torso bobbing."},
                "Inhale as you settle back; exhale as you pour the weight forward into the bow.",
                "Front knee travelling far past the toes; back heel lifting; hips twisting open; leaning over the front leg.",
                "Practise slow weight shifts in place, 8 each side, before adding any hand movements.",
                new Pose[]{WUJI, BOW_L, BOW_L_BACK, BOW_L, BOW_R, mirror(BOW_L_BACK)}),
            new Item("Empty Stance", "One leg full, one leg empty and free to move",
                "All the weight on one leg; the other foot just touches.",
                "About 90–100% on the standing leg; front foot light",
                new String[]{
                    "Shift all your weight onto one leg, bending that knee slightly and sinking into the hip.",
                    "Place the other foot forward (or to the side) with only the toe or heel touching, no weight on it.",
                    "Check you could lift the light foot instantly without wobbling or shifting your torso.",
                    "Keep hips level, spine tall, and the standing knee tracking over its toes.",
                    "Tap the light foot gently, then return it beside the standing foot and change sides."},
                "Breathe out as you settle onto the standing leg; keep breathing while you balance.",
                "Splitting the weight 50/50 so neither leg is free; leaning away from the standing leg; gripping with the toes.",
                "This is the secret of smooth stepping: empty the foot fully before you move it. 8 taps each side.",
                new Pose[]{WUJI, EMPTY_L, CRANE, EMPTY_L, EMPTY_R, mirror(CRANE)}),
        };
    }

    // ---- Movements ------------------------------------------------------
    static Item[] movements() {
        return new Item[]{
            new Item("Commencing Form", "Settle, raise and lower the arms",
                "Float the arms up, press them down, sink.",
                "Even on both feet throughout",
                new String[]{
                    "Stand in Wuji: feet hip-width, arms hanging, a minute of quiet breathing.",
                    "Slowly float both arms up in front of you to shoulder height, palms facing down, elbows soft — as if lifting something light on water.",
                    "Let the wrists soften and the palms turn to face you slightly at the top.",
                    "Press the palms gently down to waist height while bending the knees and sinking your weight.",
                    "Let the arms settle by your sides. You have arrived: calm, rooted, ready."},
                "Inhale as the arms float up; exhale as they press down and you sink.",
                "Shrugging the shoulders up; straightening the elbows stiffly; rising onto the toes as arms lift.",
                "Repeat 3 times slowly at the start of practice. It sets the pace for everything after.",
                new Pose[]{WUJI, COMM_UP, COMM_PRESS, WUJI}),
            new Item("Parting the Wild Horse's Mane", "Step out, one hand rises, one presses down",
                "Hold a ball, step, and part the hands diagonally.",
                "Shifts fully to the stepping leg (bow stance)",
                new String[]{
                    "Hold an imaginary ball in front of your belly, one hand on top, one underneath.",
                    "Shift your weight to one leg, turn slightly, and step the other foot out diagonally, heel first.",
                    "Pour your weight into the front leg (bow stance) as the top hand floats up and out to shoulder height, palm turning up.",
                    "The lower hand presses down beside the back hip, palm down. Look toward the raised hand.",
                    "Gather back to holding the ball, shift, and repeat stepping to the other side."},
                "Inhale holding the ball; exhale as you step and part the hands.",
                "Stepping before the weight has shifted; raising the shoulder with the hand; leaning into the step.",
                "Alternate sides, 4–6 steps each way, moving as if through warm water.",
                new Pose[]{HOLD_BALL, PART_L, HOLD_BALL_R, PART_R}),
            new Item("White Crane Spreads Wings", "Empty stance, one hand up, one hand down",
                "Settle back, right hand by the head, left hand by the hip.",
                "Almost all weight on the back (standing) leg",
                new String[]{
                    "Shift your weight back onto one leg and place the other foot forward, toe touching lightly (empty stance).",
                    "Raise one hand up beside your head, palm facing outward, elbow dropped and soft.",
                    "Press the other hand down beside the opposite hip, palm facing down.",
                    "Open the chest gently, lengthen the spine, and look forward calmly — like a crane pausing before flight.",
                    "Hold for a few breaths, then gather the hands and repeat on the other side."},
                "Inhale as the hand rises; exhale and settle into the stance.",
                "Putting weight on the front toe; lifting the shoulder of the raised hand; leaning back.",
                "Hold 3–5 slow breaths per side. Wobbling is fine — soften and re-root.",
                new Pose[]{HOLD_BALL, CRANE, EMPTY_L, mirror(CRANE)}),
            new Item("Brush Knee and Push", "Brush past the knee while the other palm pushes",
                "Step, brush the knee aside, push with the opposite palm.",
                "Bow stance — about 70% on the front leg",
                new String[]{
                    "Shift back, turn slightly, and step one foot forward, heel first.",
                    "As you pour weight into the front leg, sweep the same-side hand down past the front knee, as if brushing something off it.",
                    "At the same time the opposite palm pushes forward at chest height, fingers up, elbow still bent.",
                    "Look toward the pushing hand. The waist turns the whole movement, not just the arms.",
                    "Sit back, gather the hands, and repeat stepping with the other foot."},
                "Inhale as you step; exhale as you brush and push.",
                "Pushing with a straight, stiff arm; bending the torso over the knee; stepping too narrow.",
                "Alternate sides, 4–6 each. Keep the push soft — imagine pressing into a gentle breeze.",
                new Pose[]{HOLD_BALL, BRUSH_L, HOLD_BALL_R, BRUSH_R}),
            new Item("Playing the Pipa", "Hands cradle an instrument, heel touches down",
                "Sit back, one hand up, one hand cradling below.",
                "Weight on the back leg; front heel light",
                new String[]{
                    "Shift your weight back onto one leg and extend the other foot forward, heel touching, toes lifted.",
                    "Raise one hand to about face height, palm facing you, as if holding the neck of a lute (pipa).",
                    "The other hand cradles below it at belly height, palm up, fingers pointing toward the raised hand.",
                    "Elbows drop, shoulders relax, spine tall. The two hands face each other like holding something precious.",
                    "Hold, breathe, then step back to centre and repeat on the other side."},
                "Exhale as you sit back into the posture; breathe naturally while holding.",
                "Weight creeping onto the front heel; hands drifting far apart; collapsing the chest.",
                "Hold 3 breaths per side. This posture trains the empty/full distinction beautifully.",
                new Pose[]{HOLD_BALL, PIPA, EMPTY_L, mirror(PIPA)}),
            new Item("Repulse Monkey", "Step back, palm pushes, other hand draws to the waist",
                "Retreat slowly: push, pull, step back.",
                "Weight pours to the back leg as you retreat",
                new String[]{
                    "Raise one hand beside your ear, palm forward, the other hand resting near the opposite hip.",
                    "Step the same-side foot back, toe first, keeping most weight on the front leg at first.",
                    "Push the raised palm forward at face height while the other hand draws back to your waist.",
                    "Pour your weight into the back leg as the push completes; the front foot becomes light.",
                    "Raise the other hand by the ear and repeat, stepping back with the other foot."},
                "Inhale raising the hand; exhale as you step back and push.",
                "Stepping back with weight already on the moving foot; pushing with the shoulder; looking down at the feet.",
                "Retreat 4–6 steps, checking behind you first. Slow and unhurried, like backing away from a cliff edge you trust.",
                new Pose[]{HOLD_BALL, REPULSE_L, HOLD_BALL_R, REPULSE_R}),
            new Item("Grasp the Bird's Tail", "Ward Off, Roll Back, Press, Push — four phases",
                "Ward off, roll back, press, then push with both palms.",
                "Bow stance, pouring forward and back",
                new String[]{
                    "Ward Off: step forward into a bow stance, one forearm rounded in front of your chest as if holding a big ball; the other hand rests by the hip.",
                    "Roll Back: sit the weight back, turn the waist, and draw both hands down and back past your hip, palms turning down.",
                    "Press: bring the hands together in front of your chest, one palm against the back of the other wrist, and press gently forward as weight returns to the front leg.",
                    "Push: separate the hands to shoulder width, palms forward, sit back slightly, then push both palms forward as you pour into the bow stance.",
                    "Gather the hands, return to centre, and repeat on the other side."},
                "Exhale on Ward Off and Push; inhale on Roll Back. Let breath and weight move together.",
                "Using arm strength instead of waist and legs; elbows locking on the push; losing the rounded shape in Ward Off.",
                "This four-part sequence is the heart of tai chi. Practise it slowly, 3 times per side.",
                new Pose[]{WARD, ROLLBACK, PRESS, PUSH}),
            new Item("Wave Hands Like Clouds", "Side-stepping with hands circling like clouds",
                "Shift side to side; hands float past the face in turn.",
                "Pours fully from one leg to the other",
                new String[]{
                    "Stand with feet a little wider than hips, knees soft, weight even.",
                    "Shift all your weight to one leg. One hand floats up past your face, palm outward; the other rests low in front of the belly.",
                    "Step the empty foot sideways, then pour your weight across to it as the hands exchange — the low hand rises, the high hand sinks.",
                    "The waist turns gently with each shift; the hands circle continuously, never stopping.",
                    "Continue stepping sideways for several shifts, then reverse direction."},
                "One slow breath per shift: inhale as you gather, exhale as you pour across.",
                "Bobbing up and down; moving the foot before it is empty; hands flapping instead of circling from the waist.",
                "4–6 shifts each direction. Imagine your hands are clouds drifting across a still sky.",
                new Pose[]{WAVE_L, WAVE_C, WAVE_R, WAVE_C}),
            new Item("Golden Rooster Stands on One Leg", "Balance: knee raised, opposite hand up",
                "Stand tall on one leg, knee lifted, hand raised.",
                "100% on the standing leg",
                new String[]{
                    "Shift all your weight onto one leg and sink slightly into that hip.",
                    "Slowly raise the other knee to about hip height, toe pointing down, foot relaxed.",
                    "Raise the same-side hand up beside your head, palm forward; press the other hand down by its hip.",
                    "Lengthen the spine, soften the standing knee, and fix your gaze on a still point ahead.",
                    "Lower the foot with control, return to centre, and repeat on the other side."},
                "Inhale as you rise; exhale and settle. Keep breathing while you balance.",
                "Hopping into it; leaning away from the raised knee; holding the breath; locking the standing knee.",
                "Hold 3–5 breaths per side. Stand near a wall or chair at first — using support is smart, not cheating.",
                new Pose[]{EMPTY_L, ROOSTER_L, EMPTY_R, ROOSTER_R}),
            new Item("Closing Form", "Gather the energy, lower the hands, return to stillness",
                "Cross the wrists, open, and let the hands float down.",
                "Returns to even weight on both feet",
                new String[]{
                    "Bring the feet back to hip-width and stand tall in Wuji.",
                    "Cross the wrists gently in front of your chest, palms facing you.",
                    "Open the hands apart to shoulder width, palms turning down.",
                    "Let the hands float slowly down past the belly to rest beside your thighs, sinking the knees a little as they descend.",
                    "Stand quietly for a few breaths. Notice how you feel compared with when you started."},
                "Inhale crossing the wrists; one long exhale as the hands float down.",
                "Dropping the hands quickly; skipping the quiet standing at the end.",
                "Always close your practice this way, even after just a few minutes. The stillness is part of the form.",
                new Pose[]{CLOSE_CROSS, COMM_UP, CLOSE_DOWN, WUJI}),
        };
    }
}
