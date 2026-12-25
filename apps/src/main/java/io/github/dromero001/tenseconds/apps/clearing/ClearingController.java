package io.github.dromero001.tenseconds.apps.clearing;

import io.github.dromero001.tenseconds.apps.HttpSender;
import io.github.dromero001.tenseconds.apps.clearing.FaultyNetwork.Faults;
import io.github.dromero001.tenseconds.clearing.ClearingSystem;
import io.github.dromero001.tenseconds.iso20022.InvalidMessageException;
import io.github.dromero001.tenseconds.iso20022.Iso20022Codec;
import io.github.dromero001.tenseconds.iso20022.WireMessage;
import io.github.dromero001.tenseconds.protocol.Envelope;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ClearingController {

    private final ClearingSystem clearing;
    private final Iso20022Codec codec;
    private final FaultyNetwork network;

    ClearingController(ClearingSystem clearing, Iso20022Codec codec, FaultyNetwork network) {
        this.clearing = clearing;
        this.codec = codec;
        this.network = network;
    }

    @PostMapping(path = HttpSender.PATH, consumes = "application/xml")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void receive(@RequestHeader(HttpSender.ROLE) WireMessage.Role role, @RequestBody String xml) {
        Envelope envelope = codec.read(new WireMessage(role, xml));
        if (!envelope.to().equals(Envelope.CLEARING)) {
            throw new IllegalArgumentException("not for us");
        }
        clearing.receive(envelope.from(), envelope.message());
    }

    @GetMapping("/api/faults")
    Faults faults() {
        return network.faults();
    }

    @PutMapping("/api/faults")
    Faults misbehave(@RequestBody Faults how) {
        network.misbehave(how);
        return how;
    }

    @ExceptionHandler({InvalidMessageException.class, IllegalArgumentException.class})
    ProblemDetail notUnderstood(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, String.valueOf(e.getMessage()));
    }
}
