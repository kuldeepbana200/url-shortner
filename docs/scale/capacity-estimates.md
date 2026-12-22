# Capacity estimates and assumptions

These are planning estimates, not measured production capacity. We will revise them as the design becomes more concrete.

## Inputs

- URL creations: 100,000,000 per day.
- Read-to-write ratio: 10:1.
- Retention horizon: 10 years.
- Storage planning target: approximately 365 TB.
- For the first calculation, use 365 days per year and ignore leap days.

## Average request rates

Seconds per day = 24 × 60 × 60 = 86,400.

- Average creates/second = 100,000,000 / 86,400 ≈ **1,157**.
- Average redirects/second = 10 × 1,157 ≈ **11,574**.
- Average total requests/second ≈ **12,731**, excluding management and analytics traffic.

An average is not a peak. We must choose and test explicit peak multipliers (for example, 5× and 10×) before claiming the target is met.

## Record count

- Per 365-day year: 100 million × 365 = **36.5 billion** new mappings.
- Over 10 years: 36.5 billion × 10 = **365 billion** mappings.

The exact calendar total could be slightly higher because of leap days. Our workload assumptions should eventually state whether 100 million means a calendar-day average or a fixed 365-day year.

## Storage interpretation

365 TB / 365 billion records is approximately **1,000 bytes per record** using decimal units. This is a planning average, not the URL payload size. Actual storage also includes row metadata, indexes, replication, write-ahead logs, backups, and operational headroom. We will model these separately before selecting a final database layout.

## Base62 code-space calculation

Using 62 case-sensitive characters (`0-9`, `a-z`, `A-Z`):

- 62^6 = 56,800,235,584 possible six-character strings: not enough for 365 billion IDs.
- 62^7 = 3,521,614,606,208 possible seven-character strings: enough for 365 billion IDs.

Therefore, seven characters are the minimum fixed width that can cover the complete ten-year target. A variable-width positive-integer encoding can produce shorter codes early and grow up to seven characters as IDs increase.

A 40-bit unsigned ID space has 2^40 bit patterns. If we reserve zero and use only positive IDs, that leaves 2^40 - 1 = 1,099,511,627,775 usable values. This fits below 62^7 and offers headroom above 365 billion. This is a design candidate to validate, not a final commitment.

## Important caveats

- Base62 is an encoding, not an ID-generation algorithm. Uniqueness must come from the ID allocator and be backed by a database uniqueness constraint.
- Sequential IDs are guessable. Encoding them in Base62 does not make them secret. We will evaluate an order-preserving-independent obfuscation approach or another code policy if enumeration is a concern.
- The read path should be cache-first, but the database remains the source of truth.
