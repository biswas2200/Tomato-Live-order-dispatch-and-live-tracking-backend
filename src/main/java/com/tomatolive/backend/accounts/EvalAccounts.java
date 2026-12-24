package com.tomatolive.backend.accounts;

import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.util.List;
import java.util.UUID;

/** Accounts for automated tests. They have tokens but no password, so nobody can log in as them. */
public interface EvalAccounts {

	/** Creates accounts that belong to no outlet: customers or riders. */
	List<CurrentUser> create(Role role, int count);

	/** Creates one staff account for each outlet, in the same order. */
	List<CurrentUser> createStaff(List<UUID> outletIds);

}
