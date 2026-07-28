package com.fuzentrix.backend.security;

import com.fuzentrix.backend.entity.User;
import com.fuzentrix.backend.entity.UserPermission;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class CustomUserDetails implements UserDetails {

    private final User user;
    private final User actorUser;
    private final String impersonationPurpose;
    private final String impersonationTargetRole;
    private final String impersonationStartedAt;

    public CustomUserDetails(User user) {
        this.user = user;
        this.actorUser = null;
        this.impersonationPurpose = null;
        this.impersonationTargetRole = null;
        this.impersonationStartedAt = null;
    }

    public CustomUserDetails(
            User user,
            User actorUser,
            String impersonationPurpose,
            String impersonationTargetRole,
            String impersonationStartedAt
    ) {
        this.user = user;
        this.actorUser = actorUser;
        this.impersonationPurpose = impersonationPurpose;
        this.impersonationTargetRole = impersonationTargetRole;
        this.impersonationStartedAt = impersonationStartedAt;
    }

    public User getUser() {
        return user;
    }

    public User getActorUser() {
        return actorUser;
    }

    public UUID getId() {
        return user.getId();
    }

    public UUID getActorId() {
        return actorUser != null ? actorUser.getId() : user.getId();
    }

    public String getActorEmail() {
        return actorUser != null ? actorUser.getEmail() : user.getEmail();
    }

    public boolean isImpersonating() {
        return actorUser != null;
    }

    public String getImpersonationPurpose() {
        return impersonationPurpose;
    }

    public String getImpersonationTargetRole() {
        return impersonationTargetRole;
    }

    public String getImpersonationStartedAt() {
        return impersonationStartedAt;
    }

    public boolean hasRole(String roleName) {
        return getAuthorities().stream()
                .anyMatch(authority ->
                        authority.getAuthority().equals("ROLE_" + roleName)
                                || authority.getAuthority().equals(roleName));
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        Set<GrantedAuthority> authorities = new HashSet<>();

        addAuthorities(authorities, user);
        if (actorUser != null) {
            addAuthorities(authorities, actorUser);
        }

        return authorities;
    }

    private void addAuthorities(Set<GrantedAuthority> authorities, User sourceUser) {
        sourceUser.getRoles().forEach(role -> {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role.getName()));
            role.getPermissions().forEach(permission ->
                    authorities.add(new SimpleGrantedAuthority(permission.getName())));
        });

        for (UserPermission userPerm : sourceUser.getUserPermissions()) {
            if (userPerm.getIsGranted()) {
                authorities.add(new SimpleGrantedAuthority(userPerm.getPermission().getName()));
            } else {
                authorities.remove(new SimpleGrantedAuthority(userPerm.getPermission().getName()));
            }
        }
    }

    @Override
    public String getPassword() {
        return user.getPasswordHash();
    }

    @Override
    public String getUsername() {
        return user.getEmail();
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return user.getIsActive() != null && user.getIsActive();
    }
}
