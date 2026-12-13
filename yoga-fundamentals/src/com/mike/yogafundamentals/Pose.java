package com.mike.yogafundamentals;

import java.util.ArrayList;
import java.util.List;

/**
 * A yoga pose: written instruction plus keyframe joint positions for the
 * animated demo. Joint order in every frame:
 *  0 head, 1 neck, 2 left shoulder, 3 right shoulder, 4 left elbow,
 *  5 right elbow, 6 left wrist, 7 right wrist, 8 left hip, 9 right hip,
 * 10 left knee, 11 right knee, 12 left ankle, 13 right ankle.
 * Coordinates are normalised: x 0..1 left-to-right, y 0..1 top-to-bottom,
 * ground line at y = 0.90. Standing poses are drawn front-on; poses that
 * read better from the side use a side view (the far-side limbs are drawn
 * paler and slightly offset).
 */
public class Pose {
    public final String name;
    public final String sanskrit;
    public final String focus;
    public final String[] steps;
    public final String breath;
    public final String hold;
    public final String benefits;
    public final String mistakes;
    public final String modifications;
    /** Keyframes: [frame][joint][x,y]. */
    public final float[][][] frames;
    /** Seconds for one full animation cycle at normal speed. */
    public final float cycleSeconds;
    /** true = play forwards then backwards; false = loop round. */
    public final boolean pingPong;

    Pose(String name, String sanskrit, String focus, String[] steps, String breath,
         String hold, String benefits, String mistakes, String modifications,
         float[][][] frames, float cycleSeconds, boolean pingPong) {
        this.name = name; this.sanskrit = sanskrit; this.focus = focus;
        this.steps = steps; this.breath = breath; this.hold = hold;
        this.benefits = benefits; this.mistakes = mistakes;
        this.modifications = modifications; this.frames = frames;
        this.cycleSeconds = cycleSeconds; this.pingPong = pingPong;
    }

    /** Parse "x,y x,y ..." (14 joints) into a frame. */
    static float[][] f(String s) {
        String[] parts = s.trim().split("\\s+");
        float[][] out = new float[parts.length][2];
        for (int i = 0; i < parts.length; i++) {
            String[] xy = parts[i].split(",");
            out[i][0] = Float.parseFloat(xy[0]);
            out[i][1] = Float.parseFloat(xy[1]);
        }
        return out;
    }

    public static List<Pose> all() {
        List<Pose> p = new ArrayList<>();

        // ---------------- Mountain (front) ----------------
        p.add(new Pose("Mountain Pose", "Tadasana", "Posture, grounding and steady breathing",
            new String[]{
                "Stand with your feet together, or hip-width apart if that feels steadier. Let your weight spread evenly through both feet.",
                "Press down through all four corners of each foot and lift your kneecaps gently so your legs feel awake, not locked.",
                "Lengthen your tailbone down and draw your lower belly in lightly. Let your ribs settle over your pelvis.",
                "Roll your shoulders back and down. Arms rest by your sides, palms facing forward, fingers spread.",
                "Crown of the head reaches up, chin level, gaze soft and straight ahead. Breathe slowly and stand tall."},
            "Inhale to lengthen up through the crown; exhale to root down through the feet.",
            "Hold for 5–10 slow breaths. This is also your home base between standing poses.",
            "Builds postural awareness, leg strength and balance; calms the mind and teaches even weight distribution.",
            "Locking the knees, arching the lower back, letting the shoulders creep up to the ears, or holding the breath.",
            "Stand with feet hip-width apart or with your back against a wall for support. Sit tall in a chair if standing is difficult.",
            new float[][][]{
                f("0.50,0.16 0.50,0.25 0.43,0.27 0.57,0.27 0.40,0.42 0.60,0.42 0.39,0.56 0.61,0.56 0.46,0.52 0.54,0.52 0.46,0.71 0.54,0.71 0.46,0.90 0.54,0.90"),
                f("0.50,0.15 0.50,0.24 0.43,0.26 0.57,0.26 0.34,0.20 0.66,0.20 0.28,0.10 0.72,0.10 0.46,0.52 0.54,0.52 0.46,0.71 0.54,0.71 0.46,0.90 0.54,0.90"),
                f("0.50,0.15 0.50,0.24 0.43,0.26 0.57,0.26 0.45,0.13 0.55,0.13 0.50,0.03 0.50,0.03 0.46,0.52 0.54,0.52 0.46,0.71 0.54,0.71 0.46,0.90 0.54,0.90")},
            6f, true));

        // ---------------- Standing Forward Fold (side) ----------------
        p.add(new Pose("Standing Forward Fold", "Uttanasana", "Hamstrings, spine and a quiet mind",
            new String[]{
                "From Mountain Pose, place your hands on your hips and inhale to lengthen your spine.",
                "Exhale and hinge from the hips — not the waist — folding your torso over your legs with a long back.",
                "Bend your knees generously at first. Let your belly rest toward your thighs.",
                "Release your hands to the floor, your shins, or opposite elbows. Let your head and neck hang heavy.",
                "With each exhale, soften a little deeper. To come up, bend the knees, hands on hips, and roll up slowly."},
            "Inhale to lengthen the spine halfway up; exhale to fold a little deeper.",
            "Hold for 5–10 breaths. Come up slowly to avoid feeling dizzy.",
            "Stretches the hamstrings, calves and back; eases tension in the neck and can feel calming.",
            "Rounding hard from the lower back, locking the knees, bouncing, or forcing the head to the legs.",
            "Keep knees bent, rest hands on blocks or a chair seat, or fold only halfway with a flat back if your back is sensitive.",
            new float[][][]{
                f("0.50,0.16 0.50,0.25 0.50,0.27 0.53,0.27 0.47,0.42 0.56,0.42 0.46,0.56 0.57,0.56 0.49,0.52 0.53,0.52 0.49,0.71 0.53,0.71 0.49,0.90 0.54,0.90"),
                f("0.34,0.38 0.41,0.43 0.41,0.45 0.44,0.45 0.36,0.58 0.40,0.58 0.33,0.72 0.37,0.72 0.52,0.50 0.55,0.50 0.51,0.70 0.55,0.70 0.50,0.90 0.55,0.90"),
                f("0.38,0.78 0.44,0.70 0.44,0.72 0.47,0.72 0.42,0.81 0.45,0.81 0.42,0.89 0.46,0.89 0.53,0.50 0.56,0.50 0.47,0.70 0.51,0.70 0.50,0.90 0.55,0.90")},
            7f, true));

        // ---------------- Downward Facing Dog (side) ----------------
        p.add(new Pose("Downward Facing Dog", "Adho Mukha Svanasana", "Full-body stretch and strength",
            new String[]{
                "Start on hands and knees: wrists under shoulders, knees under hips, fingers spread wide.",
                "Tuck your toes, exhale, and lift your hips up and back so your body makes an upside-down V.",
                "Press the floor away through your palms. Lengthen your spine and let your head hang between your arms.",
                "Bend your knees if your hamstrings are tight — a long back matters more than straight legs or heels down.",
                "Pedal the feet slowly at first, then settle. Heels reach toward the floor; they do not have to touch."},
            "Inhale to lengthen the spine; exhale to press the hips up and back.",
            "Hold for 5–8 breaths, resting in Child's Pose between rounds.",
            "Stretches shoulders, hamstrings and calves; strengthens arms and legs; energising yet grounding.",
            "Dumping weight into the wrists, rounding the back to force heels down, or letting shoulders shrug to the ears.",
            "Bend the knees deeply, raise hands onto a chair seat or wall, or shorten the stance. Skip or adapt with wrist, shoulder or blood-pressure concerns.",
            new float[][][]{
                f("0.28,0.52 0.35,0.56 0.36,0.58 0.39,0.58 0.34,0.73 0.37,0.73 0.33,0.89 0.37,0.89 0.58,0.60 0.61,0.60 0.58,0.88 0.61,0.88 0.68,0.89 0.71,0.89"),
                f("0.36,0.48 0.43,0.46 0.44,0.48 0.47,0.48 0.39,0.68 0.42,0.68 0.32,0.89 0.35,0.89 0.64,0.38 0.67,0.38 0.68,0.65 0.71,0.65 0.82,0.89 0.85,0.89"),
                f("0.38,0.52 0.45,0.50 0.46,0.52 0.49,0.52 0.40,0.70 0.43,0.70 0.32,0.89 0.35,0.89 0.66,0.36 0.69,0.36 0.72,0.63 0.75,0.63 0.84,0.89 0.87,0.89")},
            7f, true));

        // ---------------- Plank (side) ----------------
        p.add(new Pose("Plank Pose", "Phalakasana", "Core, shoulders and whole-body strength",
            new String[]{
                "From hands and knees, step your feet back one at a time until your body forms one long line.",
                "Wrists under shoulders, fingers spread, press the floor away so your upper back stays broad.",
                "Draw your lower belly in and lengthen your tailbone toward your heels. Legs active, heels pressing back.",
                "Keep your neck in line with your spine, gaze down at the floor slightly ahead of your hands.",
                "Breathe steadily. Lower your knees the moment your form starts to sag — quality beats duration."},
            "Steady, even breaths; exhale to re-engage the belly if you start to sag.",
            "Hold for 3–8 breaths (about 15–40 seconds), building up gradually.",
            "Strengthens the core, shoulders, arms and legs; builds stamina and postural control.",
            "Sagging hips, lifting the hips into a tent, holding the breath, or letting the head drop or crane up.",
            "Drop your knees to the floor (keeping a straight line from knees to head), or plank with hands on a wall or counter.",
            new float[][][]{
                f("0.24,0.50 0.31,0.54 0.32,0.56 0.35,0.56 0.31,0.72 0.34,0.72 0.31,0.89 0.34,0.89 0.56,0.60 0.59,0.60 0.57,0.88 0.60,0.88 0.67,0.89 0.70,0.89"),
                f("0.20,0.44 0.27,0.48 0.28,0.50 0.31,0.50 0.29,0.68 0.32,0.68 0.29,0.89 0.32,0.89 0.55,0.63 0.58,0.63 0.70,0.76 0.73,0.76 0.86,0.88 0.89,0.88"),
                f("0.20,0.46 0.27,0.50 0.28,0.52 0.31,0.52 0.29,0.70 0.32,0.70 0.29,0.89 0.32,0.89 0.55,0.66 0.58,0.66 0.70,0.78 0.73,0.78 0.86,0.88 0.89,0.88")},
            6f, true));

        // ---------------- Cobra (side) ----------------
        p.add(new Pose("Cobra Pose", "Bhujangasana", "Gentle backbend, chest and spine",
            new String[]{
                "Lie face down with legs extended, tops of the feet on the floor, forehead resting down.",
                "Place your palms under your shoulders, elbows tucked close to your ribs.",
                "Inhale and press lightly through your hands, lifting your chest using your back muscles — elbows stay bent.",
                "Roll your shoulders back and down, lengthen the back of your neck, gaze forward or slightly down.",
                "Keep hips and legs pressing into the floor. Exhale to lower down slowly, forehead last."},
            "Inhale to lift the chest; exhale to lower down with control.",
            "Hold for 3–6 breaths, or flow up and down with the breath a few times.",
            "Strengthens the back, opens the chest and shoulders, and counteracts slouching.",
            "Pushing into straight arms, shrugging shoulders to ears, craning the neck, or pinching the lower back.",
            "Lift only a few inches (Baby Cobra), rest forearms down in Sphinx Pose, or place a folded blanket under the hips. Avoid if it causes back pain.",
            new float[][][]{
                f("0.24,0.80 0.31,0.82 0.32,0.84 0.35,0.84 0.30,0.88 0.34,0.88 0.34,0.89 0.37,0.89 0.56,0.84 0.59,0.84 0.72,0.86 0.75,0.86 0.88,0.88 0.90,0.88"),
                f("0.27,0.58 0.33,0.64 0.34,0.66 0.37,0.66 0.31,0.78 0.34,0.78 0.35,0.89 0.38,0.89 0.51,0.84 0.54,0.84 0.68,0.86 0.71,0.86 0.87,0.88 0.90,0.88"),
                f("0.26,0.52 0.33,0.60 0.34,0.62 0.37,0.62 0.30,0.76 0.33,0.76 0.35,0.89 0.38,0.89 0.51,0.84 0.54,0.84 0.68,0.86 0.71,0.86 0.87,0.88 0.90,0.88")},
            6f, true));

        // ---------------- Child's Pose (side) ----------------
        p.add(new Pose("Child's Pose", "Balasana", "Rest, release and slow breathing",
            new String[]{
                "Kneel on the floor with big toes touching. Sit your hips back toward your heels.",
                "Separate your knees as wide as feels comfortable — wider gives your belly and chest more room.",
                "Exhale and fold forward, walking your hands out in front of you, palms down.",
                "Rest your forehead on the floor, a block, or your stacked hands. Let your back round and soften.",
                "Breathe into your back body. This is a rest pose — stay as long as you need."},
            "Slow, deep breaths; feel the back ribs expand on each inhale.",
            "Hold for 8–15 breaths, or 1–3 minutes as a resting pose.",
            "Gently stretches the back, hips and shoulders; calms the nervous system; a safe place to rest anytime.",
            "Forcing hips to heels or forehead to floor, or holding tension in the shoulders.",
            "Place a pillow between calves and thighs, a bolster under the chest, or keep knees together. Avoid deep knee flexion if knees are sore.",
            new float[][][]{
                f("0.46,0.30 0.46,0.39 0.46,0.41 0.49,0.41 0.44,0.55 0.51,0.55 0.43,0.68 0.52,0.68 0.52,0.66 0.55,0.66 0.50,0.88 0.54,0.88 0.66,0.89 0.69,0.89"),
                f("0.34,0.62 0.42,0.66 0.43,0.68 0.46,0.68 0.35,0.78 0.38,0.78 0.24,0.88 0.27,0.88 0.60,0.74 0.63,0.74 0.52,0.88 0.56,0.88 0.68,0.89 0.71,0.89"),
                f("0.30,0.80 0.38,0.77 0.39,0.79 0.42,0.79 0.28,0.84 0.31,0.84 0.16,0.89 0.19,0.89 0.62,0.78 0.65,0.78 0.52,0.88 0.56,0.88 0.68,0.89 0.71,0.89")},
            8f, true));

        // ---------------- Cat-Cow (side, looping) ----------------
        p.add(new Pose("Cat-Cow", "Marjaryasana–Bitilasana", "Spinal mobility synced with breath",
            new String[]{
                "Come to hands and knees: wrists under shoulders, knees under hips, back flat like a tabletop.",
                "Inhale into Cow: drop your belly toward the floor, lift your chest and tailbone, gaze slightly up.",
                "Exhale into Cat: press the floor away, round your back toward the ceiling, tuck chin and tailbone.",
                "Move slowly between the two, letting the breath lead — one full breath per round.",
                "Keep arms straight and movement in the spine, not rocking forward and back."},
            "Inhale for Cow (belly drops, chest lifts); exhale for Cat (back rounds).",
            "Flow for 6–10 rounds, moving at the pace of your breath.",
            "Warms and mobilises the whole spine, eases back stiffness, and teaches breath-led movement.",
            "Moving too fast, bending the elbows, or only moving the head and neck.",
            "Place a blanket under sore knees, make fists or use forearms for sore wrists, or do it seated in a chair.",
            new float[][][]{
                f("0.24,0.52 0.31,0.54 0.32,0.56 0.35,0.56 0.31,0.72 0.34,0.72 0.31,0.89 0.34,0.89 0.58,0.58 0.61,0.58 0.58,0.88 0.61,0.88 0.68,0.89 0.71,0.89"),
                f("0.20,0.44 0.28,0.50 0.29,0.52 0.32,0.52 0.29,0.70 0.32,0.70 0.29,0.89 0.32,0.89 0.58,0.52 0.61,0.52 0.58,0.88 0.61,0.88 0.68,0.89 0.71,0.89"),
                f("0.28,0.62 0.34,0.56 0.35,0.58 0.38,0.58 0.34,0.73 0.37,0.73 0.33,0.89 0.36,0.89 0.57,0.62 0.60,0.62 0.57,0.88 0.60,0.88 0.67,0.89 0.70,0.89")},
            6f, false));

        // ---------------- Warrior I (front) ----------------
        p.add(new Pose("Warrior I", "Virabhadrasana I", "Leg strength, focus and stamina",
            new String[]{
                "From standing, step your left foot forward about 3–4 feet and turn your right foot out slightly, heel grounded.",
                "Bend your front knee toward 90 degrees, tracking over the ankle — knee in line with the toes.",
                "Square your hips toward the front as much as comfortable; back leg straight and strong.",
                "Inhale and sweep your arms overhead, palms facing each other or together, shoulders down away from ears.",
                "Gaze forward or up. Breathe and hold, then straighten the front leg and repeat on the other side."},
            "Inhale to lengthen up through the arms; exhale to sink a little deeper into the front leg.",
            "Hold for 5–8 breaths per side.",
            "Strengthens legs, glutes and core; opens hips and chest; builds focus and endurance.",
            "Front knee caving inward or passing far beyond the ankle, back heel lifting, or arching the lower back.",
            "Shorten the stance, bend the front knee less, keep hands on hips or at heart centre, or use a wall for balance.",
            new float[][][]{
                f("0.50,0.16 0.50,0.25 0.43,0.27 0.57,0.27 0.40,0.42 0.60,0.42 0.39,0.56 0.61,0.56 0.46,0.52 0.54,0.52 0.46,0.71 0.54,0.71 0.46,0.90 0.54,0.90"),
                f("0.48,0.18 0.48,0.27 0.41,0.29 0.55,0.29 0.36,0.44 0.58,0.44 0.32,0.56 0.60,0.56 0.44,0.55 0.52,0.55 0.34,0.70 0.64,0.70 0.28,0.90 0.78,0.90"),
                f("0.48,0.16 0.48,0.25 0.41,0.27 0.55,0.27 0.43,0.13 0.53,0.13 0.48,0.02 0.48,0.02 0.44,0.54 0.52,0.54 0.30,0.68 0.66,0.70 0.26,0.90 0.80,0.90")},
            7f, true));

        // ---------------- Warrior II (front) ----------------
        p.add(new Pose("Warrior II", "Virabhadrasana II", "Strong legs, open hips, steady gaze",
            new String[]{
                "Step your feet wide apart. Turn your left foot out 90 degrees, right foot slightly in, heels roughly in line.",
                "Bend your left knee over the left ankle, thigh working toward parallel with the floor.",
                "Keep your torso upright and centred — do not lean over the front leg. Hips open to the side.",
                "Extend both arms out at shoulder height, palms down, reaching through the fingertips.",
                "Turn your head to gaze over your front hand. Hold, breathe, then switch sides."},
            "Inhale to lengthen through both arms; exhale to sink into the front knee.",
            "Hold for 5–8 breaths per side.",
            "Strengthens legs, ankles and shoulders; opens hips and chest; builds stamina and concentration.",
            "Front knee caving in, torso leaning forward, shoulders shrugging, or back foot rolling in.",
            "Bend the front knee less, shorten the stance, rest hands on hips, or practise with your back to a wall.",
            new float[][][]{
                f("0.50,0.16 0.50,0.25 0.43,0.27 0.57,0.27 0.40,0.42 0.60,0.42 0.39,0.56 0.61,0.56 0.46,0.52 0.54,0.52 0.46,0.71 0.54,0.71 0.46,0.90 0.54,0.90"),
                f("0.48,0.17 0.48,0.26 0.41,0.28 0.55,0.28 0.30,0.36 0.65,0.36 0.20,0.42 0.75,0.42 0.44,0.54 0.52,0.54 0.33,0.69 0.65,0.69 0.25,0.90 0.78,0.90"),
                f("0.44,0.17 0.48,0.26 0.41,0.28 0.55,0.28 0.28,0.28 0.68,0.28 0.15,0.28 0.81,0.28 0.44,0.54 0.52,0.54 0.30,0.68 0.67,0.69 0.23,0.90 0.80,0.90")},
            7f, true));

        // ---------------- Triangle (front) ----------------
        p.add(new Pose("Triangle Pose", "Trikonasana", "Side-body stretch and leg strength",
            new String[]{
                "Step feet wide, left foot turned out, right foot slightly in — a similar stance to Warrior II.",
                "Straighten both legs (soften the front knee if needed) and reach your arms out to the sides.",
                "Inhale and reach your left hand far to the left, lengthening your whole left side.",
                "Exhale and lower the left hand to your shin, a block, or the floor — keeping both sides of the waist long.",
                "Extend your right arm toward the ceiling, stacking shoulders. Gaze up, forward, or down. Repeat on the other side."},
            "Inhale to lengthen the spine; exhale to settle into the side bend without collapsing.",
            "Hold for 5–8 breaths per side.",
            "Stretches hamstrings, hips and side waist; strengthens legs; opens the chest.",
            "Collapsing the chest toward the floor, bending forward instead of sideways, or locking the front knee.",
            "Rest the lower hand on a block, chair or shin — never force it to the floor. Keep top hand on hip if the neck is sore.",
            new float[][][]{
                f("0.50,0.16 0.50,0.25 0.43,0.27 0.57,0.27 0.28,0.27 0.72,0.27 0.14,0.27 0.86,0.27 0.46,0.52 0.54,0.52 0.36,0.71 0.64,0.71 0.24,0.90 0.78,0.90"),
                f("0.40,0.20 0.45,0.27 0.40,0.30 0.51,0.25 0.30,0.40 0.58,0.14 0.24,0.54 0.63,0.03 0.47,0.53 0.55,0.53 0.36,0.71 0.65,0.71 0.24,0.90 0.78,0.90"),
                f("0.34,0.30 0.40,0.34 0.36,0.38 0.46,0.31 0.29,0.55 0.50,0.18 0.26,0.74 0.51,0.05 0.48,0.53 0.56,0.53 0.36,0.71 0.65,0.71 0.24,0.90 0.78,0.90")},
            7f, true));

        // ---------------- Tree (front) ----------------
        p.add(new Pose("Tree Pose", "Vrksasana", "Balance, focus and calm",
            new String[]{
                "Stand in Mountain Pose and shift your weight into your left foot, spreading the toes for grip.",
                "Place the sole of your right foot on your left ankle, calf, or inner thigh — never directly on the knee.",
                "Press foot and leg into each other. Open the right knee to the side, hips facing forward.",
                "Bring palms together at your heart. Fix your gaze on one still point.",
                "If steady, grow your branches: raise your arms overhead. Wobbling is normal — smile and reset. Repeat on the other side."},
            "Slow, steady breaths; inhale to grow taller, exhale to root down.",
            "Hold for 5–10 breaths per side.",
            "Improves balance and concentration; strengthens ankles, legs and core.",
            "Placing the foot on the knee joint, holding the breath, or staring at a moving point.",
            "Keep toes on the floor like a kickstand, hold a wall or chair, or keep hands at heart centre.",
            new float[][][]{
                f("0.50,0.16 0.50,0.25 0.43,0.27 0.57,0.27 0.40,0.42 0.60,0.42 0.39,0.56 0.61,0.56 0.46,0.52 0.54,0.52 0.46,0.71 0.54,0.71 0.46,0.90 0.54,0.90"),
                f("0.48,0.16 0.48,0.25 0.41,0.27 0.55,0.27 0.36,0.40 0.58,0.40 0.48,0.40 0.48,0.40 0.44,0.52 0.52,0.52 0.44,0.71 0.70,0.66 0.44,0.90 0.46,0.62"),
                f("0.48,0.15 0.48,0.24 0.41,0.26 0.55,0.26 0.43,0.12 0.53,0.12 0.48,0.02 0.48,0.02 0.44,0.52 0.52,0.52 0.44,0.71 0.72,0.64 0.44,0.90 0.46,0.60")},
            7f, true));

        // ---------------- Bridge (side) ----------------
        p.add(new Pose("Bridge Pose", "Setu Bandha Sarvangasana", "Glutes, back strength, open chest",
            new String[]{
                "Lie on your back, knees bent, feet flat and hip-width apart, heels under your knees.",
                "Arms rest by your sides, palms down. Press through your feet and arms.",
                "Inhale and lift your hips toward the ceiling, rolling up through the spine.",
                "Keep knees hip-width, thighs parallel. Roll shoulders under slightly to open the chest.",
                "Breathe at the top, then exhale and roll down slowly, one vertebra at a time."},
            "Inhale to lift the hips; exhale to roll down slowly.",
            "Hold for 5–8 breaths, or lift and lower with the breath 5–8 times.",
            "Strengthens glutes, hamstrings and back; opens chest and hip flexors; gently energising.",
            "Knees splaying wide, pushing through the toes, or over-arching and crunching the neck.",
            "Place a block or pillow under the sacrum for a supported, restful version. Move feet closer if hamstrings cramp.",
            new float[][][]{
                f("0.20,0.82 0.27,0.83 0.28,0.85 0.31,0.85 0.38,0.87 0.40,0.87 0.47,0.88 0.49,0.88 0.48,0.83 0.51,0.83 0.62,0.66 0.65,0.66 0.64,0.89 0.67,0.89"),
                f("0.20,0.82 0.27,0.83 0.28,0.85 0.31,0.85 0.38,0.87 0.40,0.87 0.47,0.88 0.49,0.88 0.50,0.68 0.53,0.68 0.62,0.60 0.65,0.60 0.64,0.89 0.67,0.89"),
                f("0.20,0.82 0.27,0.83 0.28,0.85 0.31,0.85 0.38,0.87 0.40,0.87 0.47,0.88 0.49,0.88 0.51,0.62 0.54,0.62 0.62,0.57 0.65,0.57 0.64,0.89 0.67,0.89")},
            6f, true));

        // ---------------- Seated Forward Fold (side) ----------------
        p.add(new Pose("Seated Forward Fold", "Paschimottanasana", "Hamstrings, back and inner quiet",
            new String[]{
                "Sit with legs extended in front of you. Flex your feet, toes pointing up.",
                "Inhale, sit tall, and lengthen your spine. Place hands beside your hips to help you lift.",
                "Exhale and hinge from the hips, reaching your chest toward your feet — lead with the heart, not the head.",
                "Rest hands on shins, feet, or a strap around the feet. Bend knees if your back rounds a lot.",
                "Soften a little more with each exhale. To finish, inhale and roll up to sitting tall."},
            "Inhale to lengthen the spine; exhale to fold a little deeper.",
            "Hold for 8–12 breaths.",
            "Stretches the entire back body — hamstrings, calves and spine; calming and introspective.",
            "Rounding and pulling with the arms, forcing the head to the knees, or holding the breath.",
            "Sit on a folded blanket, bend the knees, or loop a belt around the feet. Keep a flat back if you have back issues.",
            new float[][][]{
                f("0.36,0.44 0.36,0.53 0.36,0.55 0.39,0.55 0.34,0.69 0.42,0.69 0.33,0.82 0.43,0.82 0.38,0.80 0.41,0.80 0.58,0.83 0.61,0.83 0.80,0.86 0.83,0.86"),
                f("0.44,0.52 0.41,0.60 0.42,0.62 0.45,0.62 0.52,0.72 0.55,0.72 0.64,0.82 0.67,0.82 0.39,0.80 0.42,0.80 0.58,0.83 0.61,0.83 0.80,0.86 0.83,0.86"),
                f("0.64,0.72 0.56,0.74 0.57,0.76 0.60,0.76 0.68,0.82 0.71,0.82 0.79,0.86 0.82,0.86 0.39,0.80 0.42,0.80 0.58,0.82 0.61,0.82 0.80,0.86 0.83,0.86")},
            8f, true));

        // ---------------- Corpse Pose (side) ----------------
        p.add(new Pose("Corpse Pose", "Savasana", "Complete rest and integration",
            new String[]{
                "Lie flat on your back, legs extended and allowed to fall open naturally.",
                "Arms rest a little away from your body, palms facing up, fingers soft.",
                "Close your eyes. Let your whole body be heavy — heels, hips, shoulders and head melting into the floor.",
                "Breathe naturally and let thoughts drift by without chasing them. Scan from toes to crown, releasing tension.",
                "To finish, deepen the breath, wiggle fingers and toes, roll to one side, and sit up slowly."},
            "Natural, unforced breathing; longer exhales help you let go.",
            "Rest for 2–5 minutes at the end of practice (longer is wonderful).",
            "Allows body and mind to absorb the practice; lowers stress and restores energy.",
            "Skipping it, fidgeting, or falling asleep every time (a sign you need more rest — no judgement).",
            "Place a pillow under the knees, a blanket over you for warmth, or lie on your side if your back prefers it.",
            new float[][][]{
                f("0.16,0.82 0.23,0.83 0.25,0.85 0.28,0.85 0.33,0.88 0.36,0.88 0.40,0.89 0.43,0.89 0.46,0.84 0.49,0.84 0.64,0.86 0.67,0.86 0.84,0.87 0.87,0.87"),
                f("0.16,0.81 0.23,0.82 0.25,0.83 0.28,0.83 0.33,0.87 0.36,0.87 0.40,0.89 0.43,0.89 0.46,0.83 0.49,0.83 0.64,0.85 0.67,0.85 0.84,0.87 0.87,0.87")},
            8f, true));

        return p;
    }
}
