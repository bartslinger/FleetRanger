-- Flights of uploads that name another controller than the one that sent
-- them (an RC Plus 2's, or older logs kept on a controller): the sending
-- controller's, as new uploads are.
update flights f
set rc_serial = l.controller_serial
from raw_logs l
where f.raw_log_id = l.id
  and l.controller_serial is not null
  and f.rc_serial is distinct from l.controller_serial;

-- Controllers known only from those logs: never paired, unnamed, and now
-- named by no flight.
delete from remote_controllers r
where r.token_sha256 is null and r.name is null
  and not exists (select 1 from flights f
                  where f.organisation_id = r.organisation_id
                    and f.rc_serial = r.serial);
