public class Verify {
    static int early=1000, mid=4000, late=40000, growthEvery=5, growthAmount=8000, centuryBonus=25000;
    static int req(int lv) {
        if (lv < 50) return early;
        if (lv < 100) return mid;
        int g = (lv - 100) / growthEvery;
        int c = Math.max(0, (lv - 100) / 100);
        return late + g * growthAmount + c * centuryBonus;
    }
    public static void main(String[] a) {
        System.out.println("Lv92 req=" + req(91));
        System.out.println("Lv100->101 req=" + req(100));
        System.out.println("Scaled kill at 100 (14*0.25)=" + Math.max(1, (int)Math.round(14*0.25)));
        System.out.println("Kills for 101=" + (req(100) / Math.max(1, (int)Math.round(14*0.25))));
    }
}
