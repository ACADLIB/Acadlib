package com.mycompany.librarysystemm;

import java.sql.*;
import java.time.LocalDate;
import java.util.*;

public final class Database {
    private static final String URL = "jdbc:mysql://localhost:3306/acadlib_db?useSSL=false&serverTimezone=Asia/Manila";
    private static final String USER = System.getenv().getOrDefault("ACADLIB_DB_USER", "root");
    private static final String PASSWORD = System.getenv().getOrDefault("ACADLIB_DB_PASSWORD", "");
    private Database() {}

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASSWORD);
    }
    public static void testConnection() throws SQLException {
        try (Connection c = getConnection()) { if (!c.isValid(3)) throw new SQLException("Connection is not valid."); }
    }
    public static Map<String,Object> findUser(String login, String password) throws SQLException {
        String sql = "SELECT user_id,student_id,first_name,last_name,email,age,program_year,username,password,role FROM users WHERE (username=? OR email=?) AND password=? LIMIT 1";
        try (Connection c=getConnection(); PreparedStatement p=c.prepareStatement(sql)) {
            p.setString(1,login); p.setString(2,login); p.setString(3,password);
            try(ResultSet r=p.executeQuery()) { if(!r.next()) return null; Map<String,Object> m=new HashMap<>();
                for(String k:new String[]{"user_id","student_id","first_name","last_name","email","age","program_year","username","password","role"}) m.put(k,r.getObject(k)); return m; }
        }
    }
    public static List<Map<String,Object>> getUsers() throws SQLException {
        List<Map<String,Object>> out=new ArrayList<>();
        try(Connection c=getConnection(); PreparedStatement p=c.prepareStatement("SELECT user_id,student_id,first_name,last_name,email,age,program_year,username,password,role FROM users ORDER BY user_id"); ResultSet r=p.executeQuery()) {
            while(r.next()){ Map<String,Object> m=new HashMap<>(); for(String k:new String[]{"user_id","student_id","first_name","last_name","email","age","program_year","username","password","role"}) m.put(k,r.getObject(k)); out.add(m); }
        } return out;
    }
    public static List<Map<String,Object>> getBooks() throws SQLException {
        List<Map<String,Object>> out=new ArrayList<>();
        String sql="SELECT book_id,isbn,title,author,category,genre,book_type,description,image_path,quantity,available_quantity FROM books ORDER BY book_id";
        try(Connection c=getConnection(); PreparedStatement p=c.prepareStatement(sql); ResultSet r=p.executeQuery()) {
            while(r.next()){ Map<String,Object> m=new HashMap<>(); for(String k:new String[]{"book_id","isbn","title","author","category","genre","book_type","description","image_path","quantity","available_quantity"}) m.put(k,r.getObject(k)); out.add(m); }
        } return out;
    }
    public static List<Map<String,Object>> getTransactions(int userId) throws SQLException {
        List<Map<String,Object>> out=new ArrayList<>();
        String sql="SELECT t.transaction_id,t.user_id,t.book_id,b.isbn,b.title,t.borrow_date,t.due_date,t.return_date,t.status FROM transactions t JOIN books b ON b.book_id=t.book_id WHERE t.user_id=? ORDER BY t.transaction_id DESC";
        try(Connection c=getConnection(); PreparedStatement p=c.prepareStatement(sql)){ p.setInt(1,userId); try(ResultSet r=p.executeQuery()){
            while(r.next()){ Map<String,Object> m=new HashMap<>(); for(String k:new String[]{"transaction_id","user_id","book_id","isbn","title","borrow_date","due_date","return_date","status"}) m.put(k,r.getObject(k)); out.add(m); }
        }} return out;
    }
    public static boolean borrowBook(int userId,int bookId,LocalDate due) throws SQLException {
        try(Connection c=getConnection()){ c.setAutoCommit(false); try {
            try(PreparedStatement p=c.prepareStatement("UPDATE books SET available_quantity=available_quantity-1 WHERE book_id=? AND available_quantity>0")){p.setInt(1,bookId); if(p.executeUpdate()==0){c.rollback();return false;}}
            try(PreparedStatement p=c.prepareStatement("INSERT INTO transactions(user_id,book_id,borrow_date,due_date,status) VALUES(?,?,CURDATE(),?,'BORROWED')")){p.setInt(1,userId);p.setInt(2,bookId);p.setDate(3,java.sql.Date.valueOf(due));p.executeUpdate();}
            c.commit(); return true;
        } catch(SQLException e){c.rollback();throw e;} finally{c.setAutoCommit(true);} }
    }
    public static boolean returnBook(int transactionId) throws SQLException {
        try(Connection c=getConnection()){ c.setAutoCommit(false); try {
            int bookId; try(PreparedStatement p=c.prepareStatement("SELECT book_id FROM transactions WHERE transaction_id=? AND status IN ('BORROWED','OVERDUE') FOR UPDATE")){p.setInt(1,transactionId);try(ResultSet r=p.executeQuery()){if(!r.next()){c.rollback();return false;}bookId=r.getInt(1);}}
            try(PreparedStatement p=c.prepareStatement("UPDATE transactions SET status='RETURNED',return_date=CURDATE() WHERE transaction_id=? AND status IN ('BORROWED','OVERDUE')")){p.setInt(1,transactionId);if(p.executeUpdate()==0){c.rollback();return false;}}
            try(PreparedStatement p=c.prepareStatement("UPDATE books SET available_quantity=LEAST(quantity,available_quantity+1) WHERE book_id=?")){p.setInt(1,bookId);p.executeUpdate();}
            c.commit();return true;
        } catch(SQLException e){c.rollback();throw e;} finally{c.setAutoCommit(true);} }
    }
    public static int addUser(String id,String first,String last,String email,int age,String program,String username,String password,String role) throws SQLException {
        try(Connection c=getConnection();PreparedStatement p=c.prepareStatement("INSERT INTO users(student_id,first_name,last_name,email,age,program_year,username,password,role) VALUES(?,?,?,?,?,?,?,?,?)",Statement.RETURN_GENERATED_KEYS)){
            p.setString(1,id);p.setString(2,first);p.setString(3,last);p.setString(4,email);p.setInt(5,age);p.setString(6,program);p.setString(7,username);p.setString(8,password);p.setString(9,role.toUpperCase());p.executeUpdate();try(ResultSet r=p.getGeneratedKeys()){return r.next()?r.getInt(1):-1;}
        }
    }
    public static int addBook(String isbn,String title,String author,String genre,String type,String image,int quantity) throws SQLException {
        String category = type.equalsIgnoreCase("Scholarly Work") ? "Research" : "Books";
        try(Connection c=getConnection();PreparedStatement p=c.prepareStatement("INSERT INTO books(isbn,title,author,category,genre,book_type,image_path,quantity,available_quantity) VALUES(?,?,?,?,?,?,?,?,?)",Statement.RETURN_GENERATED_KEYS)){
            p.setString(1,isbn);p.setString(2,title);p.setString(3,author);p.setString(4,category);p.setString(5,genre);p.setString(6,genre);p.setString(7,image);p.setInt(8,quantity);p.setInt(9,quantity);p.executeUpdate();try(ResultSet r=p.getGeneratedKeys()){return r.next()?r.getInt(1):-1;}
        }
    }
    public static void updateBook(int id,String isbn,String title,String author,String genre,String type,String image) throws SQLException {
        String category=type.equalsIgnoreCase("Scholarly Work")?"Research":"Books";
        try(Connection c=getConnection();PreparedStatement p=c.prepareStatement("UPDATE books SET isbn=?,title=?,author=?,category=?,genre=?,book_type=?,image_path=? WHERE book_id=?")){p.setString(1,isbn);p.setString(2,title);p.setString(3,author);p.setString(4,category);p.setString(5,genre);p.setString(6,genre);p.setString(7,image);p.setInt(8,id);p.executeUpdate();}
    }
    public static void deleteBook(int id) throws SQLException { try(Connection c=getConnection();PreparedStatement p=c.prepareStatement("DELETE FROM books WHERE book_id=? AND available_quantity=quantity")){p.setInt(1,id);p.executeUpdate();} }
    public static void addBookmark(int userId,int bookId) throws SQLException {try(Connection c=getConnection();PreparedStatement p=c.prepareStatement("INSERT IGNORE INTO bookmarks(user_id,book_id) VALUES(?,?)")){p.setInt(1,userId);p.setInt(2,bookId);p.executeUpdate();}}
    public static void removeBookmark(int userId,int bookId) throws SQLException {try(Connection c=getConnection();PreparedStatement p=c.prepareStatement("DELETE FROM bookmarks WHERE user_id=? AND book_id=?")){p.setInt(1,userId);p.setInt(2,bookId);p.executeUpdate();}}
    public static List<Integer> getBookmarks(int userId) throws SQLException {List<Integer> a=new ArrayList<>();try(Connection c=getConnection();PreparedStatement p=c.prepareStatement("SELECT book_id FROM bookmarks WHERE user_id=?")){p.setInt(1,userId);try(ResultSet r=p.executeQuery()){while(r.next())a.add(r.getInt(1));}}return a;}
}
