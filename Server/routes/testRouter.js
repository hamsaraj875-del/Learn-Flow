//external modules 

const express = require("express");

//internal modules

const testController = require("../controllers/testController");

const testRouter = express.Router();


app.post("/mcq",testController.createMcqTest);
app.post("/question",testController.createWrittenTest);
app.post("/question/result",testController.questionTestResult);
app.post("/written/document",upload.single("pdf"),testController.createWrittenDocumentTest);
app.post("/mcq/result",testController.testResultUpdate);
app.post("/mcq/document",upload.single("pdf"),testController.createMcqDocumentTest);


module.exports = testRouter;