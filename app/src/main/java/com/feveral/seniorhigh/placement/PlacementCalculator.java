package com.feveral.seniorhigh.placement;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 落點分析計算（與 iOS PlacementController.swift 相同規則）。
 * <ul>
 *   <li>學測：最近一年第一階段篩選門檻，依超額篩選規則：高於門檻通過、低於未通過、同分比下一項，全部同分算通過。
 *       需術科 / APCS 或篩選資料不完整的校系不列入。</li>
 *   <li>分科：60 級分制加權總分 vs 最近一年最低錄取分數。學測科目用分科成績單上的 60 級分，
 *       沒填則以 15 級分 ×4 估算（標 ≈）。最低錄取分數為「-----」視為去年未額滿。需術科的校系不列入。</li>
 * </ul>
 */
public class PlacementCalculator {

    public enum Subject {
        CHINESE("國", "國文", true), ENGLISH("英", "英文", true), MATH_A("數A", "數學A", true),
        MATH_B("數B", "數學B", true), SOCIAL("社", "社會", true), NATURE("自", "自然", true),
        MATH_ADVANCE("數甲", "數學甲", false), MATH_BASIC("數乙", "數學乙", false), PHYSICS("物", "物理", false),
        CHEMISTRY("化", "化學", false), BIOLOGY("生", "生物", false), HISTORY("歷", "歷史", false),
        GEOGRAPHY("地", "地理", false), CIVICS("公", "公民與社會", false);

        public final String code;
        public final String displayName;
        public final boolean isBasic;

        Subject(String code, String displayName, boolean isBasic) {
            this.code = code;
            this.displayName = displayName;
            this.isBasic = isBasic;
        }

        public static Subject fromCode(String code) {
            for (Subject s : values()) if (s.code.equals(code)) return s;
            return null;
        }

        public static List<Subject> basic() {
            List<Subject> list = new ArrayList<>();
            for (Subject s : values()) if (s.isBasic) list.add(s);
            return list;
        }

        public static List<Subject> designated() {
            List<Subject> list = new ArrayList<>();
            for (Subject s : values()) if (!s.isBasic) list.add(s);
            return list;
        }
    }

    /** One result row. */
    public static class Row {
        public final String school;
        public final String department;
        public final String detail;
        public final String badge;
        public final int badgeKind; // 0 = good, 1 = tie / near
        public final boolean isBasic;

        Row(String school, String department, String detail, String badge, int badgeKind, boolean isBasic) {
            this.school = school;
            this.department = department;
            this.detail = detail;
            this.badge = badge;
            this.badgeKind = badgeKind;
            this.isBasic = isBasic;
        }
    }

    public static class Result {
        public final List<Row> pass = new ArrayList<>();
        public final List<Row> near = new ArrayList<>();
        public int missing = 0;
        public boolean usedEstimate = false;
    }

    // ---------------------------------------------------------------- 學測

    private static class Step {
        final String label;
        final List<Subject> subjects;
        final int cutoff;

        Step(String label, List<Subject> subjects, int cutoff) {
            this.label = label;
            this.subjects = subjects;
            this.cutoff = cutoff;
        }
    }

    private static class BasicCandidate {
        String school;
        String department;
        List<Step> steps = new ArrayList<>();
        double competitiveness;

        String detail() {
            if (steps.isEmpty()) return "篩選：去年未進行篩選";
            StringBuilder sb = new StringBuilder("篩選：");
            for (int i = 0; i < steps.size(); i++) {
                if (i > 0) sb.append(" → ");
                sb.append(steps.get(i).label).append(' ').append(steps.get(i).cutoff);
            }
            return sb.toString();
        }
    }

    // ---------------------------------------------------------------- 分科

    private static final String[][] DESIGNATED_COLUMNS = {
            {"chinese", "國"}, {"english", "英"}, {"mathAdvance", "數甲"}, {"mathBasic", "數乙"},
            {"mathA", "數A"}, {"mathB", "數B"}, {"physical", "物"}, {"chemistry", "化"}, {"biological", "生"},
            {"geography", "地"}, {"history", "歷"}, {"citizen", "公"}, {"society", "社"}, {"nature", "自"}};

    private static class DesignatedCandidate {
        String school;
        String department;
        List<Subject> subjects = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        double cutoff;      // <= 0 means 未額滿
        boolean notFull;

        double competitiveness() {
            double total = 0;
            for (double w : weights) total += w;
            return total > 0 ? cutoff / (total * 60) : 0;
        }

        String detail(double mine, boolean estimated) {
            StringBuilder sb = new StringBuilder("採計：");
            for (int i = 0; i < subjects.size(); i++) {
                if (i > 0) sb.append(' ');
                sb.append(subjects.get(i).code).append('×').append(format(weights.get(i)));
            }
            sb.append('\n').append(notFull ? "去年未額滿" : "去年最低 " + format(cutoff))
                    .append("・你 ").append(estimated ? "≈" : "").append(format(mine));
            return sb.toString();
        }
    }

    private final List<BasicCandidate> basicCandidates = new ArrayList<>();
    private final List<DesignatedCandidate> designatedCandidates = new ArrayList<>();
    public int basicSkipped = 0;
    public int designatedSkipped = 0;

    public PlacementCalculator(SQLiteDatabase db, String basicYear, String designatedYear) {
        loadBasic(db, basicYear);
        loadDesignated(db, designatedYear);
    }

    private void loadBasic(SQLiteDatabase db, String year) {
        String[] orders = {"firstOrder", "secondOrder", "thirdOrder", "fourthOrder", "fifthOrder", "sixthOrder"};
        String[] grades = {"firstGrade", "secondGrade", "thirdGrade", "fourthGrade", "fifthGrade", "sixthGrade"};
        try (Cursor c = db.rawQuery("SELECT * FROM Basic WHERE year = ?", new String[]{year})) {
            while (c.moveToNext()) {
                BasicCandidate candidate = new BasicCandidate();
                candidate.school = c.getString(c.getColumnIndexOrThrow("school"));
                candidate.department = c.getString(c.getColumnIndexOrThrow("department"));
                boolean ok = true;
                for (int i = 0; i < orders.length && ok; i++) {
                    int oi = c.getColumnIndexOrThrow(orders[i]);
                    int gi = c.getColumnIndexOrThrow(grades[i]);
                    String label = c.isNull(oi) ? "" : c.getString(oi).trim();
                    if (label.isEmpty()) continue;
                    int type = c.getType(gi);
                    if (type != Cursor.FIELD_TYPE_FLOAT && type != Cursor.FIELD_TYPE_INTEGER) { ok = false; break; }
                    List<Subject> subjects = new ArrayList<>();
                    for (String token : label.split("\\+")) {
                        Subject s = Subject.fromCode(token.trim());
                        if (s == null || !s.isBasic) { ok = false; break; }
                        subjects.add(s);
                    }
                    if (ok) candidate.steps.add(new Step(label, subjects, (int) Math.round(c.getDouble(gi))));
                }
                if (!ok) { basicSkipped++; continue; }
                candidate.competitiveness = candidate.steps.isEmpty() ? 0
                        : (double) candidate.steps.get(0).cutoff / candidate.steps.get(0).subjects.size();
                basicCandidates.add(candidate);
            }
        }
    }

    private void loadDesignated(SQLiteDatabase db, String year) {
        try (Cursor c = db.rawQuery("SELECT * FROM Designated WHERE year = ?", new String[]{year})) {
            while (c.moveToNext()) {
                int skillIndex = c.getColumnIndexOrThrow("skill");
                if (isNumber(c, skillIndex) && c.getDouble(skillIndex) != 0) { designatedSkipped++; continue; }
                DesignatedCandidate candidate = new DesignatedCandidate();
                candidate.school = c.getString(c.getColumnIndexOrThrow("school"));
                candidate.department = c.getString(c.getColumnIndexOrThrow("department"));
                for (String[] col : DESIGNATED_COLUMNS) {
                    int i = c.getColumnIndexOrThrow(col[0]);
                    if (isNumber(c, i) && c.getDouble(i) != 0) {
                        candidate.subjects.add(Subject.fromCode(col[1]));
                        candidate.weights.add(c.getDouble(i));
                    }
                }
                if (candidate.subjects.isEmpty()) { designatedSkipped++; continue; }
                int gi = c.getColumnIndexOrThrow("allGrade");
                candidate.cutoff = isNumber(c, gi) ? c.getDouble(gi) : 0;
                candidate.notFull = candidate.cutoff <= 0;
                designatedCandidates.add(candidate);
            }
        }
    }

    private static boolean isNumber(Cursor c, int index) {
        int type = c.getType(index);
        return type == Cursor.FIELD_TYPE_FLOAT || type == Cursor.FIELD_TYPE_INTEGER;
    }

    // ---------------------------------------------------------------- evaluation

    /** @param scores 學測 15 級分（學測科目）與分科 60 級分（分科科目） */
    public Result evaluateBasic(Map<Subject, Integer> scores) {
        Result result = new Result();
        List<Object[]> pass = new ArrayList<>();   // {candidate, margin}
        List<Object[]> near = new ArrayList<>();
        for (BasicCandidate candidate : basicCandidates) {
            if (candidate.steps.isEmpty()) { pass.add(new Object[]{candidate, 99}); continue; }
            Integer outcome = null; // >0 pass margin, 0 tie, <0 short
            boolean missing = false;
            for (Step step : candidate.steps) {
                int total = 0;
                for (Subject s : step.subjects) {
                    Integer v = scores.get(s);
                    if (v == null) { missing = true; break; }
                    total += v;
                }
                if (missing) break;
                if (total != step.cutoff) { outcome = total - step.cutoff; break; }
            }
            if (missing) continue;
            if (outcome == null) outcome = 0;
            if (outcome >= 0) pass.add(new Object[]{candidate, outcome});
            else if (outcome >= -2) near.add(new Object[]{candidate, outcome});
        }
        Collections.sort(pass, (a, b) -> {
            int cmp = Double.compare(((BasicCandidate) b[0]).competitiveness, ((BasicCandidate) a[0]).competitiveness);
            return cmp != 0 ? cmp : Integer.compare((int) a[1], (int) b[1]);
        });
        Collections.sort(near, (a, b) -> {
            int cmp = Integer.compare((int) b[1], (int) a[1]);
            return cmp != 0 ? cmp : Double.compare(((BasicCandidate) b[0]).competitiveness,
                    ((BasicCandidate) a[0]).competitiveness);
        });
        for (Object[] item : pass) {
            BasicCandidate c = (BasicCandidate) item[0];
            int margin = (int) item[1];
            String badge = margin == 99 ? "未篩選" : margin == 0 ? "同分可過" : "+" + margin + " 級分";
            result.pass.add(new Row(c.school, c.department, c.detail(), badge, margin == 0 ? 1 : 0, true));
        }
        for (Object[] item : near) {
            BasicCandidate c = (BasicCandidate) item[0];
            result.near.add(new Row(c.school, c.department, c.detail(), "差 " + (-(int) item[1]), 1, true));
        }
        return result;
    }

    /**
     * @param scores  學測 15 級分與分科 60 級分
     * @param basic60 學測科目的 60 級分（分科成績單上），沒有則以 15 級分 ×4 估算
     */
    public Result evaluateDesignated(Map<Subject, Integer> scores, Map<Subject, Integer> basic60) {
        Result result = new Result();
        List<Object[]> pass = new ArrayList<>();   // {candidate, mine, estimated}
        List<Object[]> near = new ArrayList<>();
        for (DesignatedCandidate candidate : designatedCandidates) {
            double sum = 0;
            boolean estimated = false;
            boolean missing = false;
            for (int i = 0; i < candidate.subjects.size(); i++) {
                Subject s = candidate.subjects.get(i);
                Integer score;
                if (!s.isBasic) {
                    score = scores.get(s);
                } else if (basic60.get(s) != null) {
                    score = basic60.get(s);
                } else if (scores.get(s) != null) {
                    score = scores.get(s) * 4;
                    estimated = true;
                } else {
                    score = null;
                }
                if (score == null) { missing = true; break; }
                sum += candidate.weights.get(i) * score;
            }
            if (missing) { result.missing++; continue; }
            double margin = sum - candidate.cutoff;
            if (candidate.notFull || margin >= -0.005) {
                pass.add(new Object[]{candidate, sum, estimated});
                result.usedEstimate |= estimated;
            } else if (margin >= -10) {
                near.add(new Object[]{candidate, sum, estimated});
                result.usedEstimate |= estimated;
            }
        }
        Collections.sort(pass, (a, b) -> Double.compare(((DesignatedCandidate) b[0]).competitiveness(),
                ((DesignatedCandidate) a[0]).competitiveness()));
        Collections.sort(near, (a, b) -> Double.compare(
                (double) b[1] - ((DesignatedCandidate) b[0]).cutoff, (double) a[1] - ((DesignatedCandidate) a[0]).cutoff));
        for (Object[] item : pass) {
            DesignatedCandidate c = (DesignatedCandidate) item[0];
            double mine = (double) item[1];
            boolean estimated = (boolean) item[2];
            String prefix = estimated ? "≈" : "";
            double margin = mine - c.cutoff;
            String badge;
            int kind = 0;
            if (c.notFull) {
                badge = "未額滿";
            } else if (Math.abs(margin) < 0.005) {
                badge = prefix + "同分";
                kind = 1;
            } else {
                badge = prefix + "+" + format(margin);
            }
            result.pass.add(new Row(c.school, c.department, c.detail(mine, estimated), badge, kind, false));
        }
        for (Object[] item : near) {
            DesignatedCandidate c = (DesignatedCandidate) item[0];
            double mine = (double) item[1];
            boolean estimated = (boolean) item[2];
            result.near.add(new Row(c.school, c.department, c.detail(mine, estimated),
                    (estimated ? "≈" : "") + "差 " + format(c.cutoff - mine), 1, false));
        }
        return result;
    }

    // ---------------------------------------------------------------- helpers

    static String format(double value) {
        String text = String.format(Locale.US, "%.2f", value);
        while (text.contains(".") && (text.endsWith("0") || text.endsWith("."))) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    /** Same rule as the search pages ("資工" matches 資訊工程): characters in order, gaps allowed. */
    public static boolean fuzzyMatches(String keyword, String school, String department) {
        String k = keyword.replaceAll("\\s", "");
        if (k.isEmpty()) return true;
        return isSubsequence(k, school) || isSubsequence(k, department) || isSubsequence(k, school + department);
    }

    private static boolean isSubsequence(String needle, String haystack) {
        int i = 0;
        for (int j = 0; j < haystack.length() && i < needle.length(); j++) {
            if (haystack.charAt(j) == needle.charAt(i)) i++;
        }
        return i == needle.length();
    }
}
