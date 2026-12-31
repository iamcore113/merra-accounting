package org.merra.entities.embedded;

import java.io.Serializable;
import java.util.Objects;

import org.merra.enums.PaymentTermTypes;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class PaymentTermsEmb implements Serializable {
    private static final long serialVersionUID = 1L;

    @JsonAlias({ "Bills", "BILLS" })
    private Term bills;

    @JsonAlias({ "Sales", "SALES" })
    private Term sales;

    public PaymentTermsEmb() {
    }

    public PaymentTermsEmb(Term bills, Term sales) {
        this.bills = bills;
        this.sales = sales;
    }

    public Term getBills() {
        return bills;
    }

    public void setBills(Term bills) {
        this.bills = bills;
    }

    public Term getSales() {
        return sales;
    }

    public void setSales(Term sales) {
        this.sales = sales;
    }

    public boolean isEmpty() {
        return (bills == null || bills.isEmpty()) && (sales == null || sales.isEmpty());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof PaymentTermsEmb that)) {
            return false;
        }
        return Objects.equals(bills, that.bills) && Objects.equals(sales, that.sales);
    }

    @Override
    public int hashCode() {
        return Objects.hash(bills, sales);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Term implements Serializable {
        private static final long serialVersionUID = 1L;

        @JsonAlias({ "Day", "DAY" })
        private Integer day;

        @JsonAlias({ "Type", "TYPE" })
        private PaymentTermTypes type;

        public Term() {
        }

        public Term(Integer day, PaymentTermTypes type) {
            this.day = day;
            this.type = type;
        }

        public Integer getDay() {
            return day;
        }

        public void setDay(Integer day) {
            this.day = day;
        }

        public PaymentTermTypes getType() {
            return type;
        }

        public void setType(PaymentTermTypes type) {
            this.type = type;
        }

        public boolean isEmpty() {
            return day == null && type == null;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Term that)) {
                return false;
            }
            return Objects.equals(day, that.day) && type == that.type;
        }

        @Override
        public int hashCode() {
            return Objects.hash(day, type);
        }
    }
}
