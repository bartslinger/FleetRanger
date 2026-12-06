-- The paired controller that uploaded the log: its flight counts as that
-- controller's, whatever serial DJI wrote in the log. Null: an import.
alter table raw_logs add column controller_serial text;

-- Uploads so far, by the controller serial in their stored path
-- (raw/<serial>/FlightRecord/…), compared exactly.
update raw_logs l
set controller_serial = r.serial
from remote_controllers r
where r.organisation_id = l.organisation_id
  and l.path like 'raw/%/FlightRecord/%'
  and split_part(l.path, '/', 2) = r.serial;

-- Uploads that failed only because the log's serial wasn't the controller's:
-- processed again.
update raw_logs
set status = 'pending', attempts = 0, last_error = null, processed_at = null,
    next_attempt_at = now(), claimed_until = null
where status = 'failed' and controller_serial is not null
  and last_error = 'no group for this flight: the controller is unknown';
