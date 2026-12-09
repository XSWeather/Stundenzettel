package dev.yooproject.delivery;

import dev.yooproject.export.ReportService.Report;

import java.io.IOException;

public interface ReportSender {

    void send(Report report) throws IOException;
}
