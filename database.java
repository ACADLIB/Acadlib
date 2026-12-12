package com.mycompany.librarysystemm;

import java.sql.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

public final class Database {
    private static final String URL = "jdbc:mysql://localhost:3306/acadlib_db?useSSL=false&serverTimezone=Asia/Manila&allowPublicKeyRetrieval=true";
    private static final String USER = System.getenv().getOrDefault("ACADLIB_DB_USER", "root");
    private static final String PASSWORD = System.getenv().getOrDefault("ACADLIB_DB_PASSWORD", "");

    private Database() {}

    public static Connection connect() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASSWORD);
    }

    public static void testConnection() throws SQLException {
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.executeQuery("SELECT 1");
        }
    }

    private static Map<String,Object> row(ResultSet rs) throws SQLException {
        ResultSetMetaData md = rs.getMetaData();
        Map<String,Object> m = new LinkedHashMap<>();
        for (int i=1; i<=md.getColumnCount(); i++) m.put(md.getColumnLabel(i), rs.getObject(i));
        return m;
    }

    private static List<Map<String,Object>> query(String sql, Object... args) throws SQLException {
        try (Connection c=connect(); PreparedStatement p=c.prepareStatement(sql)) {
            for (int i=0;i<args.length;i++) p.setObject(i+1,args[i]);
            try (ResultSet r=p.executeQuery()) {
                List<Map<String,Object>> out=new ArrayList<>();
                while(r.next()) out.add(row(r));
                return out;
            }
        }
    }

    private static int update(String sql, Object... args) throws SQLException {
        try (Connection c=connect(); PreparedStatement p=c.prepareStatement(sql)) {
            for (int i=0;i<args.length;i++) p.setObject(i+1,args[i]);
            return p.executeUpdate();
        }
    }

    public static List<Map<String,Object>> getUsers() throws SQLException {
        return query("SELECT user_id, student_id, first_name, last_name, email, age, program_year, username, password, role, profile_image_path FROM users ORDER BY user_id");
    }

    public static List<Map<String,Object>> getBooks() throws SQLException {
        return query("SELECT b.book_id, b.isbn, b.title, b.author, b.category, b.genre, b.book_type, b.description, b.image_path, b.quantity, b.available_quantity, GREATEST(0, b.available_quantity - (SELECT COUNT(*) FROM reservations r WHERE r.book_id=b.book_id AND UPPER(r.status) IN ('PENDING','APPROVED','ACCEPTED'))) AS effective_available_quantity FROM books b ORDER BY b.book_id");
    }

    public static Map<String,Object> findUser(String username, String password) throws SQLException {
        List<Map<String,Object>> rows=query("SELECT user_id, student_id, first_name, last_name, email, age, program_year, username, password, role, profile_image_path FROM users WHERE (username=? OR email=?) AND password=? LIMIT 1", username, username, password);
        return rows.isEmpty()?null:rows.get(0);
    }

    public static int addUser(String studentId, String first, String last, String email, int age,
                              String program, String username, String password, String role) throws SQLException {
        String sql="INSERT INTO users(student_id,first_name,last_name,email,age,program_year,username,password,role) VALUES(?,?,?,?,?,?,?,?,?)";
        try(Connection c=connect(); PreparedStatement p=c.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS)) {
            p.setString(1,studentId); p.setString(2,first); p.setString(3,last); p.setString(4,email);
            if(age<=0) p.setNull(5,Types.INTEGER); else p.setInt(5,age);
            p.setString(6,program); p.setString(7,username); p.setString(8,password); p.setString(9,role.toUpperCase(Locale.ROOT));
            p.executeUpdate(); try(ResultSet k=p.getGeneratedKeys()){if(k.next()) return k.getInt(1);}
        }
        throw new SQLException("User insert did not return an ID.");
    }

    public static void updateUserProfile(int userId, String first, String last, String email,
                                         int age, String program, String password, String imagePath) throws SQLException {
        update("UPDATE users SET first_name=?,last_name=?,email=?,age=?,program_year=?,password=?,profile_image_path=? WHERE user_id=?",
            first,last,email,age<=0?null:age,program,password,imagePath==null?"":imagePath,userId);
    }

    public static int addBook(String isbn, String title, String author, String genre,
                              String type, String imagePath, int quantity) throws SQLException {
        String category = "Scholarly Work".equalsIgnoreCase(type) ? "Scholarly Work" : "Books";
        String sql="INSERT INTO books(isbn,title,author,category,genre,book_type,image_path,quantity,available_quantity) VALUES(?,?,?,?,?,?,?,?,?)";
        try(Connection c=connect(); PreparedStatement p=c.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS)) {
            p.setString(1,isbn); p.setString(2,title); p.setString(3,author); p.setString(4,category);
            p.setString(5,genre); p.setString(6,type); p.setString(7,imagePath==null?"":imagePath);
            p.setInt(8,Math.max(1,quantity)); p.setInt(9,Math.max(1,quantity)); p.executeUpdate();
            try(ResultSet k=p.getGeneratedKeys()){if(k.next()) return k.getInt(1);}
        }
        throw new SQLException("Book insert did not return an ID.");
    }

    public static void updateBook(int bookId, String isbn, String title, String author,
                                  String genre, String type, String imagePath) throws SQLException {
        String category="Scholarly Work".equalsIgnoreCase(type)?"Scholarly Work":"Books";
        update("UPDATE books SET isbn=?,title=?,author=?,category=?,genre=?,book_type=?,image_path=? WHERE book_id=?",
            isbn,title,author,category,genre,type,imagePath==null?"":imagePath,bookId);
    }

    public static void deleteBook(int bookId) throws SQLException {
        try(Connection c=connect()) {
            c.setAutoCommit(false);
            try {
                try(PreparedStatement p=c.prepareStatement("DELETE FROM bookmarks WHERE book_id=?")){p.setInt(1,bookId);p.executeUpdate();}
                try(PreparedStatement p=c.prepareStatement("DELETE FROM reservations WHERE book_id=? AND status IN ('CANCELLED','COMPLETED','REJECTED','RETURNED')")){p.setInt(1,bookId);p.executeUpdate();}
                try(PreparedStatement p=c.prepareStatement("DELETE FROM books WHERE book_id=? AND NOT EXISTS (SELECT 1 FROM transactions WHERE book_id=? AND status IN ('BORROWED','OVERDUE'))")){p.setInt(1,bookId);p.setInt(2,bookId); if(p.executeUpdate()==0) throw new SQLException("This book has active borrowing records and cannot be deleted.");}
                c.commit();
            } catch(SQLException e){c.rollback();throw e;} finally{c.setAutoCommit(true);}
        }
    }

    public static List<Map<String,Object>> getTransactions(int userId) throws SQLException {
        return query("SELECT t.transaction_id,t.user_id,t.book_id,t.borrow_date,t.due_date,t.return_date,t.status,b.isbn,b.title FROM transactions t JOIN books b ON b.book_id=t.book_id WHERE t.user_id=? ORDER BY t.transaction_id DESC",userId);
    }

    public static boolean borrowBook(int userId, int bookId, LocalDate dueDate) throws SQLException {
        try(Connection c=connect()) {
            c.setAutoCommit(false);
            try {
                int changed;
                try(PreparedStatement p=c.prepareStatement("UPDATE books SET available_quantity=available_quantity-1 WHERE book_id=? AND available_quantity>0")) {p.setInt(1,bookId);changed=p.executeUpdate();}
                if(changed==0){c.rollback();return false;}
                try(PreparedStatement p=c.prepareStatement("INSERT INTO transactions(user_id,book_id,borrow_date,due_date,status) VALUES(?,?,CURDATE(),?,'BORROWED')")) {p.setInt(1,userId);p.setInt(2,bookId);p.setDate(3,java.sql.Date.valueOf(dueDate));p.executeUpdate();}
                c.commit(); return true;
            } catch(SQLException e){c.rollback();throw e;} finally{c.setAutoCommit(true);}
        }
    }

    public static boolean returnBook(int transactionId) throws SQLException {
        try(Connection c=connect()) {
            c.setAutoCommit(false);
            try {
                int bookId;
                try(PreparedStatement p=c.prepareStatement("SELECT book_id FROM transactions WHERE transaction_id=? AND status IN ('BORROWED','OVERDUE') FOR UPDATE")){p.setInt(1,transactionId);try(ResultSet r=p.executeQuery()){if(!r.next()){c.rollback();return false;}bookId=r.getInt(1);}}
                try(PreparedStatement p=c.prepareStatement("UPDATE transactions SET status='RETURNED',return_date=CURDATE() WHERE transaction_id=?")){p.setInt(1,transactionId);p.executeUpdate();}
                try(PreparedStatement p=c.prepareStatement("UPDATE books SET available_quantity=LEAST(quantity,available_quantity+1) WHERE book_id=?")){p.setInt(1,bookId);p.executeUpdate();}
                c.commit();return true;
            } catch(SQLException e){c.rollback();throw e;} finally{c.setAutoCommit(true);}
        }
    }

    public static List<Integer> getBookmarks(int userId) throws SQLException {
        List<Integer> ids=new ArrayList<>();
        for(Map<String,Object> m:query("SELECT book_id FROM bookmarks WHERE user_id=?",userId)) ids.add(((Number)m.get("book_id")).intValue());
        return ids;
    }
    public static void addBookmark(int userId,int bookId) throws SQLException { update("INSERT IGNORE INTO bookmarks(user_id,book_id) VALUES(?,?)",userId,bookId); }
    public static void removeBookmark(int userId,int bookId) throws SQLException { update("DELETE FROM bookmarks WHERE user_id=? AND book_id=?",userId,bookId); }

    public static int addReservation(int userId,int bookId,LocalDate date,LocalTime time) throws SQLException {
        String sql="INSERT INTO reservations(user_id,book_id,reservation_date,reservation_time,status) VALUES(?,?,?,?,'PENDING')";
        try(Connection c=connect();PreparedStatement p=c.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS)){
            p.setInt(1,userId);p.setInt(2,bookId);p.setTimestamp(3,Timestamp.valueOf(date.atStartOfDay()));p.setTime(4,Time.valueOf(time));p.executeUpdate();
            try(ResultSet r=p.getGeneratedKeys()){if(r.next())return r.getInt(1);}
        }
        throw new SQLException("Reservation insert did not return an ID.");
    }
    public static List<Map<String,Object>> getReservations() throws SQLException {
        return query("SELECT r.reservation_id,u.student_id,b.isbn,b.title,DATE(r.reservation_date) AS reservation_day,TIME_FORMAT(r.reservation_time,'%h:%i %p') AS reservation_time,CASE r.status WHEN 'APPROVED' THEN 'Accepted' WHEN 'ACCEPTED' THEN 'Accepted' WHEN 'CANCELLED' THEN 'Rejected' WHEN 'REJECTED' THEN 'Rejected' WHEN 'COMPLETED' THEN 'Returned' WHEN 'RETURNED' THEN 'Returned' WHEN 'TO RETURN' THEN 'To Return' WHEN 'BORROWED' THEN 'Borrowed' ELSE 'Pending' END AS status FROM reservations r JOIN users u ON u.user_id=r.user_id JOIN books b ON b.book_id=r.book_id ORDER BY r.reservation_id DESC");
    }
    public static void updateReservationStatus(int reservationId, String status) throws SQLException {
        String dbStatus;
        switch (status.toUpperCase(Locale.ROOT)) {
            case "ACCEPTED": dbStatus = "ACCEPTED"; break;
            case "BORROWED": dbStatus = "BORROWED"; break;
            case "TO RETURN": dbStatus = "TO RETURN"; break;
            case "RETURNED": dbStatus = "RETURNED"; break;
            case "REJECTED": dbStatus = "REJECTED"; break;
            default: dbStatus = "PENDING";
        }

        try (Connection c = connect()) {
            c.setAutoCommit(false);
            try {
                int userId;
                int bookId;
                try (PreparedStatement p = c.prepareStatement(
                        "SELECT user_id, book_id FROM reservations WHERE reservation_id=? FOR UPDATE")) {
                    p.setInt(1, reservationId);
                    try (ResultSet r = p.executeQuery()) {
                        if (!r.next()) throw new SQLException("Reservation was not found.");
                        userId = r.getInt("user_id");
                        bookId = r.getInt("book_id");
                    }
                }

                if ("BORROWED".equals(dbStatus)) {
                    boolean alreadyBorrowed = false;
                    try (PreparedStatement p = c.prepareStatement(
                            "SELECT transaction_id FROM transactions WHERE user_id=? AND book_id=? AND status IN ('BORROWED','OVERDUE') LIMIT 1 FOR UPDATE")) {
                        p.setInt(1, userId);
                        p.setInt(2, bookId);
                        try (ResultSet r = p.executeQuery()) {
                            alreadyBorrowed = r.next();
                        }
                    }

                    if (!alreadyBorrowed) {
                        try (PreparedStatement p = c.prepareStatement(
                                "UPDATE books SET available_quantity=available_quantity-1 WHERE book_id=? AND available_quantity>0")) {
                            p.setInt(1, bookId);
                            if (p.executeUpdate() == 0) {
                                throw new SQLException("No available copies remain for this book.");
                            }
                        }

                        try (PreparedStatement p = c.prepareStatement(
                                "INSERT INTO transactions(user_id,book_id,borrow_date,due_date,status) VALUES(?,?,CURDATE(),DATE_ADD(CURDATE(), INTERVAL 7 DAY),'BORROWED')")) {
                            p.setInt(1, userId);
                            p.setInt(2, bookId);
                            p.executeUpdate();
                        }
                    }
                } else if ("RETURNED".equals(dbStatus)) {
                    int transactionId = 0;
                    try (PreparedStatement p = c.prepareStatement(
                            "SELECT transaction_id FROM transactions WHERE user_id=? AND book_id=? AND status IN ('BORROWED','OVERDUE') ORDER BY transaction_id DESC LIMIT 1 FOR UPDATE")) {
                        p.setInt(1, userId);
                        p.setInt(2, bookId);
                        try (ResultSet r = p.executeQuery()) {
                            if (r.next()) transactionId = r.getInt(1);
                        }
                    }
                    if (transactionId != 0) {
                        try (PreparedStatement p = c.prepareStatement(
                                "UPDATE transactions SET status='RETURNED', return_date=CURDATE() WHERE transaction_id=?")) {
                            p.setInt(1, transactionId);
                            p.executeUpdate();
                        }
                        try (PreparedStatement p = c.prepareStatement(
                                "UPDATE books SET available_quantity=LEAST(quantity,available_quantity+1) WHERE book_id=?")) {
                            p.setInt(1, bookId);
                            p.executeUpdate();
                        }
                    }
                }

                try (PreparedStatement p = c.prepareStatement(
                        "UPDATE reservations SET status=? WHERE reservation_id=?")) {
                    p.setString(1, dbStatus);
                    p.setInt(2, reservationId);
                    p.executeUpdate();
                }

                if ("ACCEPTED".equals(dbStatus) || "REJECTED".equals(dbStatus)) {
                    try (PreparedStatement p = c.prepareStatement(
                            "INSERT INTO reservation_status_history(reservation_id,user_id,book_id,status,changed_at) VALUES(?,?,?,?,CURRENT_TIMESTAMP)")) {
                        p.setInt(1, reservationId);
                        p.setInt(2, userId);
                        p.setInt(3, bookId);
                        p.setString(4, dbStatus);
                        p.executeUpdate();
                    }
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        }
    }

    public static List<Map<String,Object>> getReservationHistory(int userId) throws SQLException {
        return query("SELECT h.history_id,h.reservation_id,h.user_id,h.book_id,h.status,h.changed_at,b.isbn,b.title FROM reservation_status_history h LEFT JOIN books b ON b.book_id=h.book_id WHERE h.user_id=? ORDER BY h.changed_at DESC,h.history_id DESC", userId);
    }

    public static void addNotification(int userId,String message) throws SQLException {
        update("INSERT INTO notifications(user_id,notification,is_read) VALUES(?,?,0)",userId,message);
    }
    public static List<Map<String,Object>> getNotifications(int userId) throws SQLException {
        return query("SELECT notification_id,notification,created_at,is_read FROM notifications WHERE user_id=? AND is_read=0 ORDER BY notification_id",userId);
    }
    public static void markNotificationsRead(int userId) throws SQLException { update("UPDATE notifications SET is_read=1 WHERE user_id=?",userId); }

    public static void sendMessageToAll(int senderId,String content) throws SQLException {
        try(Connection c=connect();
            PreparedStatement users=c.prepareStatement("SELECT user_id FROM users WHERE user_id<>?");
            PreparedStatement insert=c.prepareStatement("INSERT INTO messages(sender_id,receiver_id,message,is_read) VALUES(?,?,?,0)")) {
            users.setInt(1,senderId);
            try(ResultSet r=users.executeQuery()) {
                while(r.next()) {
                    insert.setInt(1,senderId); insert.setInt(2,r.getInt(1)); insert.setString(3,content); insert.addBatch();
                }
            }
            insert.executeBatch();
        }
    }
    public static List<Map<String,Object>> getMessages(int userId) throws SQLException {
        return query("SELECT MIN(m.message_id) AS message_id,m.sender_id,MIN(m.receiver_id) AS receiver_id,m.message,m.sent_at,u.first_name,u.last_name FROM messages m JOIN users u ON u.user_id=m.sender_id WHERE m.sender_id=? OR m.receiver_id=? GROUP BY m.sender_id,m.message,m.sent_at,u.first_name,u.last_name ORDER BY m.sent_at",userId,userId);
    }
}
