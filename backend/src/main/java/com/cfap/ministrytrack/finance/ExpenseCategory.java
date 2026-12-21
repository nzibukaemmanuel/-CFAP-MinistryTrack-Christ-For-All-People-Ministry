package com.cfap.ministrytrack.finance;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "expense_categories")
public class ExpenseCategory {
    @Id private UUID id = UUID.randomUUID();
    private String name;
    private boolean active = true;

    protected ExpenseCategory() { }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public boolean isActive() { return active; }
}
