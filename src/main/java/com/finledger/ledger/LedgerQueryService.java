package com.finledger.ledger;

import com.finledger.common.DateRange;
import com.finledger.common.PageResponse;
import com.finledger.common.Paging;
import com.finledger.ledger.LedgerDtos.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only ledger views: statements, journal, chart of accounts and the integrity check. */
@Service
@Transactional(readOnly = true)
public class LedgerQueryService {
    private final AccountRepository accounts;
    private final JournalEntryRepository entries;
    private final JournalLineRepository lines;

    public LedgerQueryService(AccountRepository accounts, JournalEntryRepository entries, JournalLineRepository lines) {
        this.accounts = accounts;
        this.entries = entries;
        this.lines = lines;
    }

    public PageResponse<StatementLine> statement(Long accountId, DateRange range, int page, int size) {
        return PageResponse.of(lines.findForAccount(accountId, range.fromOrMin(), range.toOrMax(),
            Paging.of(page, size, Sort.unsorted())), StatementLine::of);
    }

    public List<AccountView> accounts() {
        return accounts.findAllByOrderByIdAsc().stream().map(AccountView::of).toList();
    }

    public PageResponse<EntryView> journal(DateRange range, EntryType type, int page, int size) {
        var result = entries.search(range.fromOrMin(), range.toOrMax(), type, Paging.of(page, size, Sort.unsorted()));
        return PageResponse.of(result, withLines(result.getContent())::get);
    }

    public List<EntryView> entriesFor(String sourceReference) {
        var found = entries.findBySourceReference(sourceReference);
        var views = withLines(found);
        return found.stream().map(views::get).toList();
    }

    private Map<JournalEntry, EntryView> withLines(List<JournalEntry> found) {
        if (found.isEmpty()) return Map.of();
        Map<Long, List<LineView>> byEntry = lines.findByEntryIds(found.stream().map(JournalEntry::getId).toList())
            .stream().collect(Collectors.groupingBy(l -> l.getEntry().getId(),
                Collectors.mapping(LineView::of, Collectors.toList())));
        Map<JournalEntry, EntryView> out = new HashMap<>();
        for (JournalEntry e : found) {
            out.put(e, new EntryView(e.getId(), e.getEntryType(), e.getSourceReference(), e.getDescription(),
                e.getCreatedAt(), byEntry.getOrDefault(e.getId(), List.of())));
        }
        return out;
    }

    /**
     * Proves the ledger is consistent: total debits equal total credits, every entry balances, every stored
     * balance equals the balance recomputed from its journal lines, and assets equal liabilities.
     */
    public IntegrityReport integrity() {
        BigDecimal debits = lines.total(Direction.DEBIT);
        BigDecimal credits = lines.total(Direction.CREDIT);
        List<Long> unbalanced = entries.findUnbalancedEntryIds();
        Map<Long, Object[]> totals = new HashMap<>();
        for (Object[] row : lines.totalsByAccount(Instant.parse("2000-01-01T00:00:00Z"), Instant.parse("9999-01-01T00:00:00Z"))) {
            totals.put((Long) row[0], row);
        }
        List<AccountMismatch> mismatches = new ArrayList<>();
        BigDecimal assets = BigDecimal.ZERO;
        BigDecimal liabilities = BigDecimal.ZERO;
        for (Account a : accounts.findAllByOrderByIdAsc()) {
            Object[] t = totals.get(a.getId());
            BigDecimal dr = t == null ? BigDecimal.ZERO : (BigDecimal) t[1];
            BigDecimal cr = t == null ? BigDecimal.ZERO : (BigDecimal) t[2];
            BigDecimal computed = a.getType() == AccountType.ASSET ? dr.subtract(cr) : cr.subtract(dr);
            if (computed.compareTo(a.getBalance()) != 0) {
                mismatches.add(new AccountMismatch(a.getCode(), a.getBalance(), computed));
            }
            if (a.getType() == AccountType.ASSET) assets = assets.add(a.getBalance());
            else liabilities = liabilities.add(a.getBalance());
        }
        boolean ok = debits.compareTo(credits) == 0 && unbalanced.isEmpty() && mismatches.isEmpty()
            && assets.compareTo(liabilities) == 0;
        return new IntegrityReport(ok, debits, credits, assets, liabilities, unbalanced, mismatches, Instant.now());
    }
}
