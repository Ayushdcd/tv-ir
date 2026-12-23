package com.ayush.tvremote;

import java.util.List;

public class RoutinesTest {
    public static void main(String[] a) {
        List<String> steps = Routines.find(Routines.EXAMPLE, "Run Movie Night.");
        if (steps == null || steps.size() != 5 || Routines.waitSeconds(steps.get(1)) != 3 || Routines.waitSeconds(steps.get(0)) != -1)
            throw new AssertionError("example routine " + steps);
        if (Routines.find(Routines.EXAMPLE, "open youtube") != null) throw new AssertionError("false match");
        System.out.println("routines ok");
    }
}
