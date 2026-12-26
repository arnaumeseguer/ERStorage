package com.erstorage.erstorageapi.folder;

import jakarta.persistence.*;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "folders")
public class Folder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID ownerId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Folder parent;

    private String name;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    /** When it was moved to the trash, or null if it is in use. */
    private Instant deletedAt;

    protected  Folder() {
    }
    public Folder(UUID ownerId, Folder parent, String name) {
        this.ownerId = ownerId;
        this.parent = parent;
        this.name = name;
    }

    public void rename(String newName) {
        this.name = newName;
    }

    public void moveTo(Folder newParent) {
        this.parent = newParent;
    }

    public void moveToTrash(Instant when) {
        this.deletedAt = when;
    }

    /** Takes it out of the trash, into newParent (null = My files) and with newName, which must be free there. */
    public void restore(Folder newParent, String newName) {
        this.deletedAt = null;
        this.parent = newParent;
        this.name = newName;
    }

    /**
     * True if this folder, or any folder above it, is in the trash. Uses the getters, not the fields:
     * a parent loaded lazily is a Hibernate proxy, and its fields are empty until a getter is called.
     */
    public boolean isInTrash() {
        for (Folder current = this; current != null; current = current.getParent()) {
            if (current.getDeletedAt() != null) {
                return true;
            }
        }
        return false;
    }

    public UUID getId() {return id;}
    public UUID getOwnerId() {return ownerId;}
    public Folder getParent() {return parent;}
    public String getName() {return name;}
    public Instant getCreatedAt() {return createdAt;}
    public Instant getUpdatedAt() {return updatedAt;}
    public Instant getDeletedAt() {return deletedAt;}
}
