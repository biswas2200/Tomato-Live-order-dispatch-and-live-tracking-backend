package com.tomatolive.backend.accounts.internal;

import com.tomatolive.backend.accounts.EvalAccounts;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class EvalAccountCreator implements EvalAccounts {

	private final UserAccountRepository users;

	@Override
	public List<CurrentUser> create(Role role, int count) {
		return save(IntStream.range(0, count).mapToObj(i -> UserAccount.forEval(role, null)).toList());
	}

	@Override
	public List<CurrentUser> createStaff(List<UUID> outletIds) {
		return save(outletIds.stream().map(outlet -> UserAccount.forEval(Role.OUTLET_STAFF, outlet)).toList());
	}

	private List<CurrentUser> save(List<UserAccount> accounts) {
		return users.saveAll(accounts).stream().map(UserAccount::toCurrentUser).toList();
	}

}
