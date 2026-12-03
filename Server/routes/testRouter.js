// external modules
const express = require("express");
const multer = require("multer");

// internal modules
const testController = require("../controllers/testController");

const testRouter = express.Router();

// Multer configuration
const storage = multer.memoryStorage();

const upload = multer({
    storage: storage,
    limits: {
        fileSize: 20 * 1024 * 1024
    },
    fileFilter: (req, file, cb) => {
        if (file.mimetype === "application/pdf") {
            cb(null, true);
        } else {
            cb(new Error("Only PDF files are allowed"));
        }
    }
});

// Routes
testRouter.post("/mcq", testController.createMcqTest);
testRouter.post("/question", testController.createWrittenTest);
testRouter.post("/question/result", testController.questionTestResult);

testRouter.post(
    "/written/document",
    upload.single("pdf"),
    testController.createWrittenDocumentTest
);

testRouter.post("/mcq/result", testController.testResultUpdate);

testRouter.post(
    "/mcq/document",
    upload.single("pdf"),
    testController.createMcqDocumentTest
);

module.exports = testRouter;