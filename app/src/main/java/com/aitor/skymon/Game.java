package com.aitor.skymon;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.Random;

/**
 * Logica del vpet, pasada tal cual del firmware del ESP32 (Pet.cpp):
 * hambre, fuerza, cacas, sueno, llamadas, errores de cuidado, evolucion, combates, zonas y Digimentales.
 * El tiempo es el real: al abrir la app se "pone al dia" con los segundos que han pasado.
 */
final class Game {
    static final int CALL_TIMEOUT = 7200, RECALL_AFTER = 3600, MAX_POOPS = 8;
    /** Enfermo sin curar: a los 10 minutos (despierto) es un error; si sigue enfermo, otro cada hora. */
    static final int SICK_TIMEOUT = 600, SICK_AGAIN = 3600;
    // hora de dormir y de despertar segun la etapa (los Bebe I no duermen)
    static final int[] SLEEP_HOUR = {0, 21, 21, 22, 23, 1, 1}, WAKE_HOUR = {0, 8, 8, 8, 8, 8, 8};
    static final int[] EVO_TIME = {600, 6 * 3600, 24 * 3600, 36 * 3600, 48 * 3600, 72 * 3600, 96 * 3600};
    // un 20 % mas rapido que el vpet: pide comida/fuerza y hace caca algo mas a menudo
    static final int[] HUNGER_TIME = {180, 2880, 3840, 4320, 4800, 5760, 5760};
    static final int[] STR_TIME = {180, 3840, 4800, 5760, 5760, 6720, 6720};
    /** El esfuerzo (4 corazones) baja uno cada tanto mientras esta despierto: el doble de lento que el hambre. */
    static final int[] EFFORT_TIME = {360, 5760, 7680, 8640, 9600, 11520, 11520};
    static final int[] POOP_TIME = {180, 2880, 5760, 7200, 8640, 8640, 8640};
    static final int[] MIN_WEIGHT = {5, 10, 20, 30, 40, 50, 60};

    // eventos (el mayor gana si pasan varios a la vez)
    static final int EV_NONE = 0, EV_POOP = 1, EV_WAKE = 2, EV_CALL = 3, EV_CARE_MISTAKE = 4, EV_EVOLVED = 5, EV_DIED = 6;

    // ---- estado guardado (los mismos campos que PetSave del vpet)
    int id = -1, hunger, strength, poops, sick, lightsOn = 1, careMistakes, overfeed, training;
    int battlesStage, winsStage, battlesTotal, winsTotal, age, weight;
    int evoTimer, hungerTimer, strengthTimer, poopTimer, ageTimer, callTimer, calling, dead;
    int homeBg = 9, areaUnlocked, areaCur, areaWins, digimentals, level = 1, xp;
    int effort, effortTimer;          // esfuerzo 0..4: sube combatiendo, baja con el tiempo (despierto)
    int sickTimer;                    // segundos despierto que lleva enfermo sin curar
    int sleepDisturb;                 // veces que le has encendido la luz mientras dormia (en esta etapa)
    int deathEvo;                     // 1 = la digievolucion pendiente es la de al morir
    int towerFloor = 1, towerBest;    // torre infinita: piso actual y mejor piso alcanzado
    int frozen;                      // congelado: el tiempo no corre
    long lastRealMs;                 // ultima vez que se actualizo (hora del movil)

    // ---- temporal
    int pendingEvolution = -1, lastEvolvedFrom = -1, lastXp, trainBoost;
    boolean lastLevelUp, lastWasArmor;
    final Random rnd = new Random();

    boolean hasPet() { return id >= 0; }
    Data.Digi info() { return Data.digi(id); }
    int stage() { Data.Digi d = info(); return d != null ? d.stage : 0; }

    /** Hora del dia en segundos: la del movil (asi siempre esta en hora). */
    /** Desfase de la hora del juego respecto a la del movil (segundos), para "Modificar hora". */
    static int clockOffset = 0;

    static int realClockSec() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.HOUR_OF_DAY) * 3600 + c.get(Calendar.MINUTE) * 60 + c.get(Calendar.SECOND);
    }

    static int clockSec() {
        return ((realClockSec() + clockOffset) % 86400 + 86400) % 86400;
    }

    void newEgg(int eggId) {
        boolean keep = id >= 0 || lastRealMs != 0;
        int bg = keep ? homeBg : 9, areaU = keep ? areaUnlocked : 0, ments = keep ? digimentals : 0;
        id = eggId; hunger = 4; strength = 4; poops = 0; sick = 0; lightsOn = 1; careMistakes = 0; overfeed = 0; training = 0;
        battlesStage = 0; winsStage = 0; battlesTotal = 0; winsTotal = 0; age = 0; weight = MIN_WEIGHT[0];
        evoTimer = 0; hungerTimer = 0; strengthTimer = 0; poopTimer = 0; ageTimer = 0; callTimer = 0; calling = 0; dead = 0;
        effort = 0; effortTimer = 0; sickTimer = 0; sleepDisturb = 0; deathEvo = 0;
        homeBg = bg; areaUnlocked = areaU; areaCur = 0; areaWins = 0; digimentals = ments; level = 1; xp = 0;
        pendingEvolution = -1;
        lastRealMs = System.currentTimeMillis();
    }

    int evolutionSeconds() { return EVO_TIME[Math.min(stage(), 6)]; }
    int needInterval() { return HUNGER_TIME[Math.min(stage(), 6)]; }
    int strInterval() { return STR_TIME[Math.min(stage(), 6)]; }
    int poopInterval() { return POOP_TIME[Math.min(stage(), 6)]; }
    // ---- niveles de poder
    /** Nivel maximo segun la etapa: al digievolucionar sube el techo. */
    static final int[] LEVEL_CAP = {5, 10, 20, 35, 50, 70, 99};
    /** Poder base de cada etapa y extra por Digimon (0 normal, 1 fuerte, 2 muy fuerte, 3 legendario). */
    static final int[] BASE_POWER = {50, 120, 300, 700, 1500, 3000, 5200};
    static final int[] TIER_PCT = {100, 125, 155, 190};
    static final int[] TIER = {0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,1,0,0,1,1,1,0,0,0,0,0,0,0,0,1,0,1,0,1,0,0,1,1,0,0,1,1,0,0,1,0,0,0,0,1,1,0,0,1,0,0,0,1,0,0,2,0,0,1,2,1,0,1,0,0,0,1,0,1,0,1,1,1,2,1,3,3,2,1,0,1,2,1,1,2,1,1,0,0,2,2,0,0,1,0,2,2,1,1,1,2,1,1,2,2,2,3,3,2,2,2,2,3,2,3,3,3, 1, 2, 3};   // 135 Black Tailmon, 136 Beelstarmon, 137 Mastemon
    static final String[] TIER_NAME = {"", "Fuerte", "Muy fuerte", "Legendario"};

    static int tier(int id) { return id >= 0 && id < TIER.length ? TIER[id] : 0; }
    static int levelCap(int id) { Data.Digi d = Data.digi(id); return LEVEL_CAP[Math.min(d != null ? d.stage : 0, 6)]; }
    /** Poder total: base de la etapa x extra del Digimon, +5% por cada nivel. */
    static int power(int id, int lvl) {
        Data.Digi d = Data.digi(id);
        int st = Math.min(d != null ? d.stage : 0, 6);
        lvl = Math.max(1, Math.min(lvl, LEVEL_CAP[st]));
        return Math.round(BASE_POWER[st] * TIER_PCT[tier(id)] / 100f * (1 + (lvl - 1) * 0.05f));
    }
    int power() { return power(id, level); }
    int levelCap() { return levelCap(id); }
    boolean atLevelCap() { return level >= levelCap(); }
    /** Exp para el siguiente nivel: de 100 en 100 hasta nivel 20 (2000), luego de 200 en 200, y desde 50 de 500 en 500. */
    static int xpFor(int lvl) {
        if (lvl <= 20) return 100 * lvl;
        if (lvl <= 50) return 2000 + (lvl - 20) * 200;
        return 8000 + (lvl - 50) * 500;
    }
    int xpForNext() { return xpFor(level); }
    void gainXp(int amount) {
        lastLevelUp = false;
        if (atLevelCap()) { xp = 0; return; }
        xp += amount;
        while (!atLevelCap() && xp >= xpForNext()) { xp -= xpForNext(); level++; lastLevelUp = true; }
        if (atLevelCap()) xp = 0;
    }

    /** Segundos para intentar evolucionar (-1 = ya no evoluciona). */
    int evolutionRemaining() {
        int t = evolutionSeconds();
        if (t == 0 || dead != 0 || info() == null || info().evo.isEmpty()) return -1;
        return Math.max(0, t - evoTimer);
    }

    boolean isSleepTime(int clock) {
        if (stage() == 0) return false;          // los bebes I no duermen
        int h = clock / 3600;
        int st = Math.min(stage(), 6);
        int sl = SLEEP_HOUR[st], wk = WAKE_HOUR[st];
        return sl < wk ? (h >= sl && h < wk) : (h >= sl || h < wk);     // de 1 a 8 no cruza la medianoche
    }
    boolean isSleepTime() { return isSleepTime(clockSec()); }
    boolean isAsleep() { return isSleepTime() && lightsOn == 0; }
    boolean canBattle() { return stage() >= 1; }

    private void startCall(int why) {
        if (calling != 0) return;
        calling = why;
        callTimer = 0;
    }

    static final java.util.Random RND = new java.util.Random();
    static final int DEATH_EVO_CHANCE = 30;
    /** Huecos de backup (disquetes): bk0..bk7. */
    static final String[] BK_KEYS = {"bk0", "bk1", "bk2", "bk3", "bk4", "bk5", "bk6", "bk7"};

    int winPct() { return battlesStage > 0 ? winsStage * 100 / battlesStage : 0; }

    /** Probabilidad (0..100) que da el % de victorias: al requisito o mas = 100; hasta 10 puntos menos = 50; hasta 20 menos = 20. */
    int winChance(Data.Evo c) {
        if (c.minBattles <= 0) return 100;
        int win = winPct();
        if (win >= c.minWin) return 100;
        if (win >= c.minWin - 10) return 50;
        if (win >= c.minWin - 20) return 20;
        return 0;
    }

    /** Todo menos el % de victorias (que va con probabilidad). */
    boolean meetsBase(Data.Evo c) {
        if (careMistakes < c.minCM) return false;
        if (c.maxCM >= 0 && careMistakes > c.maxCM) return false;
        if (training < c.minTr * 10) return false;                 // training va en decimas
        if (c.maxTr >= 0 && training >= (c.maxTr + 1) * 10) return false;
        if (battlesStage < c.minBattles) return false;
        if (effort < c.minEff) return false;
        if (overfeed < c.minOf) return false;
        if (c.maxOf >= 0 && overfeed > c.maxOf) return false;
        if (sleepDisturb < c.minSd) return false;
        if (c.maxSd >= 0 && sleepDisturb > c.maxSd) return false;
        return true;
    }

    /** A la que digievolucionaria SEGURO ahora mismo (para la Guia). */
    int evolutionCandidate() {
        Data.Digi d = info();
        if (d == null) return -1;
        for (Data.Evo c : d.evo) if (meetsBase(c) && winChance(c) >= 100) return c.to;
        return -1;
    }

    /** La de verdad: si el % de victorias se queda corto, se tira un dado con la probabilidad que toque. */
    int evolutionRoll() {
        Data.Digi d = info();
        if (d == null) return -1;
        for (Data.Evo c : d.evo) {
            if (!meetsBase(c)) continue;
            int ch = winChance(c);
            if (ch >= 100 || (ch > 0 && RND.nextInt(100) < ch)) return c.to;
        }
        return -1;
    }

    /** Lo que le falta para cumplir una digievolucion (vacio si ya la cumple), con lo que lleva ahora. */
    String missing(Data.Evo c) {
        java.util.List<String> m = new java.util.ArrayList<>();
        int win = battlesStage > 0 ? winsStage * 100 / battlesStage : 0;
        if (careMistakes < c.minCM) m.add(c.minCM + "+ errores (llevas " + careMistakes + ")");
        if (c.maxCM >= 0 && careMistakes > c.maxCM) m.add("máximo " + c.maxCM + " errores (llevas " + careMistakes + ")");
        if (training < c.minTr * 10) m.add(c.minTr + "+ entrenos (llevas " + trainingText(training) + ")");
        if (c.maxTr >= 0 && training >= (c.maxTr + 1) * 10) m.add("máximo " + c.maxTr + " entrenos (llevas " + trainingText(training) + ")");
        if (battlesStage < c.minBattles) m.add(c.minBattles + "+ combates en esta etapa (llevas " + battlesStage + ")");
        if (c.minBattles > 0 && win < c.minWin) {
            int ch = winChance(c);
            m.add(c.minWin + "%+ victorias en esta etapa (llevas " + win + "%" + (ch > 0 ? ": ahora un " + ch + "% de probabilidad" : "") + ")");
        }
        if (effort < c.minEff) m.add("esfuerzo " + c.minEff + "+ (tienes " + effort + ")");
        if (overfeed < c.minOf) m.add(c.minOf + "+ excesos de comida (llevas " + overfeed + ")");
        if (c.maxOf >= 0 && overfeed > c.maxOf) m.add("máximo " + c.maxOf + " excesos de comida (llevas " + overfeed + ")");
        if (sleepDisturb < c.minSd) m.add(c.minSd + "+ veces despertado de noche (llevas " + sleepDisturb + ")");
        if (c.maxSd >= 0 && sleepDisturb > c.maxSd) m.add("máximo " + c.maxSd + " veces despertado de noche (llevas " + sleepDisturb + ")");
        return String.join(", ", m);
    }

    void applyEvolution() {
        if (pendingEvolution < 0) return;
        lastEvolvedFrom = id;
        id = pendingEvolution;
        // (si era la de al morir, deathEvo se limpia abajo)
        pendingEvolution = -1;
        careMistakes = 0; training = 0; overfeed = 0; battlesStage = 0; winsStage = 0; evoTimer = 0;
        level = 1; xp = 0;                           // cada etapa empieza desde nivel 1
        effort = 0; effortTimer = 0; sleepDisturb = 0; deathEvo = 0;
        hunger = 4; strength = 4; calling = 0; sick = 0; sickTimer = 0;
        weight = Math.max(weight, MIN_WEIGHT[Math.min(stage(), 6)]);
        // si digievoluciona de noche sigue durmiendo
        if (isSleepTime()) { lightsOn = 0; callTimer = 0; }
    }

    /** Un segundo de juego (igual que secondTick del vpet). clock = hora del dia de ese segundo. */
    int secondTick(int clock) {
        if (dead != 0 || id < 0) return EV_NONE;
        int ev = EV_NONE;
        boolean asleep = isSleepTime(clock);
        // de noche con la luz encendida llama para dormir (salvo que esta noche ya se le paso una llamada sin atender)
        if (asleep && lightsOn != 0 && calling == 0 && callTimer < CALL_TIMEOUT) { startCall(3); ev = EV_CALL; }
        if (!asleep && calling == 3) calling = 0;
        if (!asleep && calling == 0) callTimer = 0;
        if (!asleep && lightsOn == 0 && clock == WAKE_HOUR[Math.min(stage(), 6)] * 3600) { lightsOn = 1; ev = Math.max(ev, EV_WAKE); }
        if (!asleep) {
            if (++hungerTimer >= needInterval()) {
                hungerTimer = 0;
                if (hunger > 0) hunger--;
                if (hunger == 0) { startCall(1); ev = Math.max(ev, EV_CALL); }
            }
            if (++strengthTimer >= strInterval()) {
                strengthTimer = 0;
                if (strength > 0) strength--;
                if (strength == 0) { startCall(2); ev = Math.max(ev, EV_CALL); }
            }
            if (++effortTimer >= EFFORT_TIME[Math.min(stage(), 6)]) {
                effortTimer = 0;
                if (effort > 0) effort--;
            }
            if (sick != 0) {
                if (++sickTimer >= SICK_TIMEOUT) {
                    careMistakes++;
                    sickTimer = SICK_TIMEOUT - SICK_AGAIN;               // el siguiente error, dentro de una hora
                    ev = Math.max(ev, EV_CARE_MISTAKE);
                }
            } else sickTimer = 0;
            if (++poopTimer >= poopInterval()) {
                poopTimer = 0;
                if (poops < MAX_POOPS) poops++;
                if (weight > MIN_WEIGHT[Math.min(stage(), 6)]) weight--;
                ev = Math.max(ev, EV_POOP);
            }
        }
        evoTimer++;                                  // la evolucion avanza tambien durmiendo
        if (calling != 0 && ++callTimer >= CALL_TIMEOUT) {
            careMistakes++;
            int why = calling;
            calling = 0;
            ev = Math.max(ev, EV_CARE_MISTAKE);
            if (why == 1) hungerTimer = Math.max(0, needInterval() - RECALL_AFTER);
            if (why == 2) strengthTimer = Math.max(0, strInterval() - RECALL_AFTER);
        }
        if (++ageTimer >= 86400) { ageTimer = 0; age++; }
        int evoT = evolutionSeconds();
        if (evoT > 0 && evoTimer >= evoT && pendingEvolution < 0) {
            int to = evolutionRoll();
            if (to >= 0) { pendingEvolution = to; ev = EV_EVOLVED; }
            else { evoTimer = 0; careMistakes = 0; }
        }
        if (careMistakes >= 20 && pendingEvolution < 0) {
            Data.Digi me = info();
            if (me != null && me.deathEvo >= 0 && RND.nextInt(100) < DEATH_EVO_CHANCE) {   // en vez de morir, se transforma
                pendingEvolution = me.deathEvo; deathEvo = 1; ev = EV_EVOLVED;
            } else { dead = 1; ev = EV_DIED; }
        }
        return ev;
    }

    /**
     * Pone el juego al dia con el tiempo real que ha pasado (tambien con la app cerrada).
     * Si hay una evolucion pendiente se para ahi, para que la app la ensene.
     */
    int catchUp() {
        long now = System.currentTimeMillis();
        if (lastRealMs == 0 || id < 0 || frozen != 0) { lastRealMs = now; return EV_NONE; }
        long secs = (now - lastRealMs) / 1000;
        if (secs <= 0) return EV_NONE;
        secs = Math.min(secs, 14L * 86400);          // como mucho dos semanas
        int clock = (int) ((clockSec() - secs % 86400 + 86400) % 86400);
        int ev = EV_NONE;
        long done = 0;
        for (; done < secs; done++) {
            clock = (clock + 1) % 86400;
            int e = secondTick(clock);
            ev = Math.max(ev, e);
            if (pendingEvolution >= 0 || dead != 0) { done++; break; }
        }
        lastRealMs += done * 1000;
        if (done >= secs) lastRealMs = now;
        return ev;
    }

    // ---------------------------------------------------------------- cuidados
    /** 0 = no come (dormido/muerto), 1 = come, 2 = come con el hambre llena (exceso de comida). */
    int feedMeat() {
        if (isAsleep() || dead != 0) return 0;
        if (hunger >= 4) { overfeed++; weight++; return 2; }
        hunger++; weight++;
        if (calling == 1) calling = 0;
        return 1;
    }

    boolean feedProtein() {
        if (isAsleep() || dead != 0 || strength >= 4) return false;
        strength++; weight += 2;
        if (calling == 2 && strength > 0) calling = 0;
        return true;
    }

    void clean() { poops = 0; }

    boolean heal() {
        if (sick == 0) return false;
        sick = 0; sickTimer = 0;
        return true;
    }

    void toggleLight() {
        if (lightsOn == 0 && isSleepTime() && dead == 0) sleepDisturb++;   // encender la luz mientras duerme lo despierta
        lightsOn = lightsOn != 0 ? 0 : 1;
        if (lightsOn == 0 && calling == 3) calling = 0;
    }

    /** Potencia 1..4 del minijuego: mas alta = mas fuerza, esfuerzo y ventaja en el siguiente combate. */
    /** Entrenos en decimas: Flojo 0,2 · Regular 0,4 · Bien 0,6 · PERFECTO 1. */
    static String trainingText(int t10) { return t10 % 10 == 0 ? String.valueOf(t10 / 10) : (t10 / 10) + "," + (t10 % 10); }

    void addTraining(int power) {
        int[] STR = {0, 0, 1, 1, 2}, EFF = {0, 2, 4, 6, 10}, BOOST = {0, 0, 4, 8, 12};
        power = Math.max(1, Math.min(4, power));
        training += EFF[power];
        strength = Math.min(4, strength + STR[power]);
        trainBoost = BOOST[power];
        gainXp(power * BASE_POWER[Math.min(stage(), 6)] / 20);
        if (weight > MIN_WEIGHT[Math.min(stage(), 6)] + 1) weight -= 2;
        if (calling == 2 && strength > 0) calling = 0;
    }

    // ---------------------------------------------------------------- combates
    private static int attrBonus(String a, String b) {
        if ("Vaccine".equals(a) && "Virus".equals(b)) return 15;
        if ("Virus".equals(a) && "Data".equals(b)) return 15;
        if ("Data".equals(a) && "Vaccine".equals(b)) return 15;
        if ("Vaccine".equals(b) && "Virus".equals(a)) return -15;
        if ("Virus".equals(b) && "Data".equals(a)) return -15;
        if ("Data".equals(b) && "Vaccine".equals(a)) return -15;
        return 0;
    }

    /**
     * Probabilidad (0-100) de que gane A. Si uno tiene un 10% mas de poder (o mas), gana siempre (100 / 0);
     * solo cuando estan a menos de un 10% se calcula con fuerza, tipo, entreno, enfermedad...
     */
    static int winChance(int idA, int strA, int lvlA, int trA, boolean sickA, int idB, int strB, int lvlB, int bonusB) {
        Data.Digi a = Data.digi(idA), b = Data.digi(idB);
        if (a == null || b == null) return 50;
        int pA = power(idA, lvlA), pB = power(idB, lvlB);
        if (pA >= pB * 1.10f) return 100;
        if (pB >= pA * 1.10f) return 0;
        // diferencia de poder relativa: el doble de poder = +45
        int pw = Math.round(90f * (pA - pB) / (pA + pB));
        int c = 50 + pw + 3 * (strA - strB)
                + (b.stage <= 1 && a.stage > b.stage ? 10 : 0)
                + attrBonus(a.attr, b.attr) + (trA > 160 ? 5 : 0) - (sickA ? 20 : 0) - bonusB;
        return Math.max(5, Math.min(95, c));
    }

    /** Suma el empujon del entreno sin pasar del 95%, salvo que el combate ya este decidido por poder (0 o 100). */
    static int withBoost(int chance, int boost) { return chance >= 100 || chance <= 0 ? chance : Math.min(95, chance + boost); }

    boolean battleAgainst(int enemyId, int enemyLevel, int bonus, boolean area) {
        int chance = withBoost(winChance(id, strength, level, training, sick != 0, enemyId, 2, enemyLevel, bonus), trainBoost);
        return battleResult(enemyId, enemyLevel, bonus, area, rnd.nextInt(100) < chance);
    }

    /** Aplica un combate con el resultado ya decidido (combates online: lo decide el que crea la sala). */
    boolean battleResult(int enemyId, int enemyLevel, int bonus, boolean area, boolean win) {
        trainBoost = 0;
        battlesStage++; battlesTotal++;
        if (win) { winsStage++; winsTotal++; }
        if (effort < 4) { effort++; effortTimer = 0; }   // combatir sube el esfuerzo (gane o pierda)
        if (weight > MIN_WEIGHT[Math.min(stage(), 6)] + 3) weight -= 4;
        if (!win && (battlesStage - winsStage) % 3 == 0 && sick == 0) { sick = 1; sickTimer = 0; }      // pelear ya no gasta un corazon
        if (area) training += 5;                     // pelear en zonas: +0,5 entrenos
        Data.Digi e = Data.digi(enemyId);
        // exp segun el poder del rival: ganar da el triple de su poder, perder un tercio
        int ep = power(enemyId, enemyLevel);
        lastXp = win ? ep * 3 / 10 + bonus * 5 : Math.max(1, ep / 30);
        gainXp(lastXp);
        return win;
    }

    int rollDigimental(int chancePct) {
        if (rnd.nextInt(100) >= chancePct) return -1;
        int[] missing = new int[14]; int n = 0;
        for (int i = 0; i < 14; i++) if ((digimentals & (1 << i)) == 0) missing[n++] = i;
        if (n == 0) return -1;
        int got = missing[rnd.nextInt(n)];
        digimentals |= 1 << got;
        return got;
    }

    /** Jogress: si los dos Digimon forman pareja devuelve en quien se fusionan (-1 si no). */
    static int jogressTarget(int a, int b) {
        for (int[] j : Data.jogress) if ((j[0] == a && j[1] == b) || (j[0] == b && j[1] == a)) return j[2];
        return -1;
    }

    int armorTarget() {
        for (int[] a : Data.armor) if (a[0] == id && (digimentals & (1 << a[1])) != 0) return a[2];
        return -1;
    }

    boolean armorEvolve() {
        for (int[] a : Data.armor)
            if (a[0] == id && (digimentals & (1 << a[1])) != 0) {
                digimentals &= ~(1 << a[1]);
                pendingEvolution = a[2];
                lastWasArmor = true;
                return true;
            }
        return false;
    }

    // ---------------------------------------------------------------- guardar / cargar
    private static final String[] FIELDS = {"id", "hunger", "strength", "poops", "sick", "lightsOn", "careMistakes", "overfeed",
            "training", "battlesStage", "winsStage", "battlesTotal", "winsTotal", "age", "weight", "evoTimer", "hungerTimer",
            "strengthTimer", "poopTimer", "ageTimer", "callTimer", "calling", "dead", "homeBg", "areaUnlocked", "areaCur",
            "areaWins", "digimentals", "level", "xp", "pendingEvolution", "frozen", "effort", "effortTimer", "sickTimer", "sleepDisturb", "deathEvo", "towerFloor", "towerBest"};

    JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            for (String f : FIELDS) o.put(f, getClass().getDeclaredField(f).getInt(this));
            o.put("lastRealMs", lastRealMs);
            o.put("tv", 2);
        } catch (Exception ignored) { }
        return o;
    }

    void fromJson(JSONObject o) {
        try {
            for (String f : FIELDS) if (o.has(f)) getClass().getDeclaredField(f).setInt(this, o.getInt(f));
            lastRealMs = o.optLong("lastRealMs", System.currentTimeMillis());
            if (!o.has("tv")) training *= 10;          // partidas antiguas: entrenos enteros -> decimas
        } catch (Exception ignored) { }
    }

    /** Guarda sin marcar cambios (solo ha pasado el tiempo). */
    void saveQuiet(Context c) { prefs(c).edit().putString("pet", toJson().toString()).apply(); }

    /** Guarda tras una accion del jugador: marca el cambio y lo sube a la nube si hay cuenta. */
    void save(Context c) {
        prefs(c).edit().putString("pet", toJson().toString()).putLong("localAt", System.currentTimeMillis()).apply();
        Cloud.soon(c);
    }

    static Game load(Context c) {
        clockOffset = prefs(c).getInt("clockOffset", 0);
        Game g = new Game();
        String s = prefs(c).getString("pet", null);
        if (s != null) try { g.fromJson(new JSONObject(s)); } catch (Exception ignored) { }
        return g;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("skymon", Context.MODE_PRIVATE); }
}
