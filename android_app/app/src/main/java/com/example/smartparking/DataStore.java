package com.example.smartparking;

import java.util.HashMap;
import java.util.Map;

// lightweight in-memory store for users and reservations
public class DataStore {
    public static class User {
        String username, password, name, email;
        String carPhoto; // path or url
        User(String u, String p, String n, String e) {
            username = u; password = p; name = n; email = e; carPhoto = "";
        }
    }

    public static class Reservation {
        int spotId;
        String type; // free or vip
        String userEmail;
        boolean paid;
        long startTime; // timestamp
        long endTime; // timestamp
        Reservation(int s, String t, String u, boolean p, long st, long et) {
            spotId = s; type = t; userEmail = u; paid = p; startTime = st; endTime = et;
        }
    }

    public static Map<String,User> users = new HashMap<>();
    public static User currentUser = null;
    public static Map<Integer, Reservation> reservations = new HashMap<>();

    // payment records keyed by spot id
    public static Map<Integer,String> payments = new HashMap<>();

    static {
        // seed test user
        users.put("test", new User("test","pass","Test User","test@example.com"));
    }
}
