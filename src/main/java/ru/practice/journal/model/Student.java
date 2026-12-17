package ru.practice.journal.model;

import java.time.LocalDate;

// Студент из контингента.
// Если приказа нет, то orderType, orderNumber и orderDate равны null.
public class Student {

    private String fio;          // ФИО
    private String orderType;    // вид приказа: "перевод", "отчисление", "академический отпуск", "зачисление"
    private String orderNumber;  // номер приказа, например "202604/01/2-ФНН"
    private LocalDate orderDate; // дата приказа

    public Student(String fio, String orderType, String orderNumber, LocalDate orderDate) {
        this.fio = fio;
        this.orderType = orderType;
        this.orderNumber = orderNumber;
        this.orderDate = orderDate;
    }

    public String getFio() {
        return fio;
    }

    public String getOrderType() {
        return orderType;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public LocalDate getOrderDate() {
        return orderDate;
    }

    // true, если у студента есть приказ
    public boolean hasOrder() {
        return orderType != null;
    }

    @Override
    public String toString() {
        if (!hasOrder()) {
            return fio;
        }
        return fio + " (" + orderType + ", № " + orderNumber + " от " + orderDate + ")";
    }
}
