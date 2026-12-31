package org.merra.dto;

import java.io.Serializable;

import org.merra.entities.embedded.PaymentTermsEmb;
import org.merra.enums.PaymentTermTypes;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PaymentTermsDto(
        @JsonAlias({ "Bills", "BILLS" }) TermDto bills,
        @JsonAlias({ "Sales", "SALES" }) TermDto sales
) implements Serializable {
    private static final long serialVersionUID = 1L;

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TermDto(
            @JsonAlias({ "Day", "DAY" }) Integer day,
            @JsonAlias({ "Type", "TYPE" }) PaymentTermTypes type
    ) implements Serializable {
        private static final long serialVersionUID = 1L;

        public boolean isEmpty() {
            return day == null && type == null;
        }
    }

    public boolean isEmpty() {
        return (bills == null || bills.isEmpty()) && (sales == null || sales.isEmpty());
    }

    public static PaymentTermsDto fromEntity(PaymentTermsEmb emb) {
        if (emb == null) {
            return new PaymentTermsDto(null, null);
        }
        TermDto billsDto = (emb.getBills() != null && !emb.getBills().isEmpty())
                ? new TermDto(emb.getBills().getDay(), emb.getBills().getType())
                : null;
        TermDto salesDto = (emb.getSales() != null && !emb.getSales().isEmpty())
                ? new TermDto(emb.getSales().getDay(), emb.getSales().getType())
                : null;
        return new PaymentTermsDto(billsDto, salesDto);
    }

    public static PaymentTermsDto fromEntityNullable(PaymentTermsEmb emb) {
        if (emb == null || emb.isEmpty()) {
            return null;
        }
        return fromEntity(emb);
    }

    public PaymentTermsEmb toEntity() {
        PaymentTermsEmb.Term billsTerm = (bills != null && !bills.isEmpty())
                ? new PaymentTermsEmb.Term(bills.day(), bills.type())
                : null;
        PaymentTermsEmb.Term salesTerm = (sales != null && !sales.isEmpty())
                ? new PaymentTermsEmb.Term(sales.day(), sales.type())
                : null;
        return new PaymentTermsEmb(billsTerm, salesTerm);
    }
}
