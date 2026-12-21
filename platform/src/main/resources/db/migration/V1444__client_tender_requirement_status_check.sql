-- CS-B1: a client tender requirement status was free text, so a value such as 'OK' passed the submit gate.
-- Anything that is not one of the four known states goes back to PENDING_REVIEW (an open state), so it is looked at again before submission.
UPDATE client_tender_requirements
   SET status = 'PENDING_REVIEW'
 WHERE status NOT IN ('PENDING_REVIEW', 'MET', 'MISSING', 'NOT_APPLICABLE');

ALTER TABLE client_tender_requirements
    ADD CONSTRAINT ck_client_tender_requirement_status
    CHECK (status IN ('PENDING_REVIEW', 'MET', 'MISSING', 'NOT_APPLICABLE'));
